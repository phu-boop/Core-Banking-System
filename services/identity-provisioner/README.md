# Identity Provisioner

Private Spring Boot workload for controlled, out-of-band Identity Role Assignment changes and the approved local Retail seed lifecycle. It is separate from the read-only Identity API, the [operator CLI](../../tools/identity-provisioner-cli/README.md), and Flyway migrations. It has no browser UI or production deployment.

## Current supported slice

- Actions: `ASSIGN_ROLE` and `REVOKE_ASSIGNMENT`.
- Assignments: `SELF`, `ACCOUNT`, and `BRANCH`. `SELF` must match the target mapping's
  `partyId`; `ACCOUNT` and `BRANCH` require canonical UUID scope IDs.
- Revocation: active `SELF`, `ACCOUNT`, or `BRANCH` assignments for the selected target.
- Roles: only a published Role Version of an active Role with at least one Permission, all of which must be `ACTIVE`.
- Operators and approvers: the token's issuer/subject must resolve to an active Identity mapping. An approver must differ from the requester; the requester cannot apply the approved request.
- Requests: dry-run is read-only; submission requires an idempotency key and stores an immutable canonical payload/hash. Approval is bound to the hash. Submission, approval, application and their audit records are transactional. Reapplying a completed request returns its completed result.
- Local seed: only `DEMO-CUST-001` can be prepared. Party, Keycloak user, Identity mapping, primary Account and pending Role Assignment are persisted/resumable; same-key retries do not reset the password or recreate owner records. After completion, an operator may create the one fixed secondary `PAYMENT`/`VND` Account `DEMO-ACC-CUST-002` for local transfer UI testing.
- The Party seed adapter consumes `partyId`, `partyType`, and `status` from the Party response; additional `PartyResponse` fields are intentionally ignored by that adapter.
- Seed completion verifies the active Party, fixed Account, Identity mapping, completed two-person `RETAIL_CUSTOMER` v1 `SELF` assignment, and Keycloak `UPDATE_PASSWORD` action before enabling login. The user must change the temporary password at first sign-in.

Organization scopes, arbitrary mapping or Party changes, user searches, automatic cleanup, and production seeding remain out of scope. The Provisioner validates `ACCOUNT` and `BRANCH` scope ID format but does not query those services to confirm resource existence or ownership; the independent approver must verify the IDs and authorization basis against the relevant system of record.

Identity migration V10 enables `transfer:submit` and `branch:read`, publishes
`RETAIL_CUSTOMER` v2 (account read + transfer submit), and publishes v3 (branch read).
For retail transfer authorization, assign `RETAIL_CUSTOMER` v2 with `SELF` scope,
`RETAIL_CUSTOMER` v1 with `ACCOUNT` scope for each permitted account, and `RETAIL_CUSTOMER`
v3 with `BRANCH` scope for the processing branch. Transfer reads these scoped grants from
Identity `/v1/identity/me`; these grants are not copied into Keycloak JWT claims.

## Private API

All routes are under `/internal/v1/provisioning` and require a bearer token. Health probes are the only public routes.

| Method | Path | Required client role | Purpose |
|---|---|---|---|
| `POST` | `/dry-runs` | `operator` | Validate a command without persistence |
| `POST` | `/requests` | `operator` | Submit immutable request; requires `Idempotency-Key` |
| `GET` | `/requests/{requestId}` | `operator` or `approver` | Read a known request |
| `POST` | `/requests/{requestId}/approve` | `approver` | Approve the exact submitted `payloadHash` |
| `POST` | `/requests/{requestId}/apply` | `operator` | Apply an approved request using its `payloadHash` |

When `IDENTITY_PROVISIONER_RETAIL_SEED_ENABLED=true`, the following fixed-target local routes are also available:

| Method | Path | Required client role | Purpose |
|---|---|---|---|
| `POST` | `/internal/v1/retail-seeds/prepare` | `operator` | Create/resume `DEMO-CUST-001`; requires `Idempotency-Key`, reason and ticket reference |
| `GET` | `/internal/v1/retail-seeds/{runId}` | `operator` or `approver` | Read stage IDs, status and safe error code |
| `POST` | `/internal/v1/retail-seeds/{runId}/complete` | `operator` | Verify owners and applied role, then enable Keycloak login |
| `POST` | `/internal/v1/retail-seeds/{runId}/secondary-account` | `operator` | For a completed seed, reverify Party, primary Account and assignment, then create the fixed second local VND Account through Account Service |

Operator tokens must have audience `identity-provisioner` and the selected role in `resource_access.identity-provisioner-cli.roles`. Authority is not inferred from caller-supplied request fields. The issuer, audience, and client ID are configuration values.

An assignment command contains `action`, `targetUserId`, `roleVersionId`, `scopeType`, `scopeId`, `validFrom`, optional `expiresAt`, `reason`, and `ticketReference`. A revocation command contains `action`, `targetUserId`, `assignmentId`, `reason`, and `ticketReference`. Requests do not accept credentials, tokens, arbitrary Identity subjects, Party details, or user searches.

## User provisioning workflow (staff-assisted onboarding)

The general user-provisioning workflow is exposed under `/internal/v1/user-provisioning` in the same workload. Unlike Retail Seed, it is not restricted to local environments. Endpoints (see `UserProvisioningController`):

| Method | Path | Authorization | Purpose |
|---|---|---|---|
| `POST` | `/requests` | JWT + Identity grant `user-provisioning:request` scope `BRANCH` matching `branchId` | Create a request; requires `Idempotency-Key`; validates branch and Party |
| `GET` | `/requests/{requestId}` | JWT + `user-provisioning:read`/`request`/`approve` grant or `operator`/`approver` client role | Read a request |
| `GET` | `/requests?branchId=...` | JWT + `user-provisioning:read`/`request`/`approve` grant in branch, or `operator`/`approver` | List branch requests |
| `POST` | `/requests/{requestId}/decisions` | JWT + `user-provisioning:approve` grant in branch; approver ≠ requester | Approve or reject |
| `POST` | `/requests/{requestId}/apply` | Client role `operator` + active Identity mapping; applies approved request | Create Party (if new), Keycloak user (disabled), mapping, optional role assignment |
| `POST` | `/requests/{requestId}/activate` | Client role `operator` + active Identity mapping | Enable login after required steps |

The workflow resolves caller grants from `authorization_grant` and role-assignment-derived grants (`hasGrant`). When enabled, `party-client-enabled` uses `OidcUserProvisioningPartyClient` (`POST /v1/customers` with `Idempotency-Key = requestId`, then `GET /internal/v1/parties/{partyId}/reference` to require `INDIVIDUAL` + `ACTIVE`); `branch-validation-enabled` uses `OidcUserProvisioningBranchClient` (`GET /internal/v1/branches/{branchId}/reference` to require `ACTIVE`). If a client is not configured or the remote service is unavailable, the stub/real client fails closed with `503` and no request is created. Validation failures map to `422`.

## Database security and migrations

The workload connects as `identity_service_provisioner`. Identity migrations V5-V7 define provisioning state, append-only audit and approval protections, transition guards, and the narrow SELECT/assignment DML grants. V9 adds immutable Retail seed requests, durable stage state, and insert-only access to Identity mappings. It cannot change Identity mappings after insertion or mutate approval/audit records. `identity_service_app` remains unable to write assignments or provisioning state. Apply schema migrations separately as `identity_service_migrator`; the application does not run Flyway.

For fresh local databases, `deploy/local/postgres/init/10-create-service-roles.sh` creates the provisioner login and needs `IDENTITY_SERVICE_PROVISIONER_PASSWORD` in `deploy/local/.env`. Existing local database volumes are not retroactively bootstrapped by changing `.env`; apply the approved database-role bootstrap procedure before running the workload.

## Configuration and local run

Set the following environment variables to non-placeholder values. HTTPS is required except for loopback HTTP when `LOCAL_DEV_ALLOW_HTTP=true`.

| Variable | Purpose |
|---|---|
| `IDENTITY_PROVISIONER_DATASOURCE_URL` | PostgreSQL JDBC URL |
| `IDENTITY_PROVISIONER_DATASOURCE_USERNAME` | Defaults to `identity_service_provisioner` |
| `IDENTITY_PROVISIONER_DATASOURCE_PASSWORD` | Provisioner database secret |
| `KEYCLOAK_ISSUER_URI` | Expected JWT `iss` |
| `KEYCLOAK_JWK_SET_URI` | Realm signing-key endpoint |
| `IDENTITY_PROVISIONER_AUDIENCE` | Required JWT audience; approved value is `identity-provisioner` |
| `IDENTITY_PROVISIONER_CLI_CLIENT_ID` | Client-role claim key; defaults to `identity-provisioner-cli` |
| `IDENTITY_PROVISIONER_RETAIL_SEED_ENABLED` | Must explicitly be `true` to expose local seed routes; defaults to `false` |
| `SEED_TARGET_ENVIRONMENT` | Must be exactly `local` when seed routes are enabled |
| `IDENTITY_PROVISIONER_DEMO_TEMP_PASSWORD` | Local-only temporary password; never logged or returned |
| `IDENTITY_PROVISIONER_PARTY_CLIENT_ID` / `..._SECRET` | Dedicated Party seed service client |
| `IDENTITY_PROVISIONER_ACCOUNT_CLIENT_ID` / `..._SECRET` | Dedicated Account seed service client |
| `IDENTITY_PROVISIONER_ADMIN_CLIENT_ID` / `..._SECRET` | Dedicated Keycloak Admin API service client |
| `PARTY_SERVICE_BASE_URL`, `ACCOUNT_SERVICE_BASE_URL` | Must resolve to loopback URLs for this local-only workflow |
| `KEYCLOAK_ADMIN_API_BASE_URL` | Local Keycloak Admin API base URL |
| `PROVISIONER_UP_KEYCLOAK_ADMIN_ENABLED` | `true` activates the real Keycloak admin client for user provisioning; defaults to `false` |
| `PROVISIONER_UP_REALM` | Keycloak realm for user provisioning; defaults to `KEYCLOAK_REALM` or `core-banking` |
| `PROVISIONER_UP_KEYCLOAK_ADMIN_URL` | Keycloak Admin API base URL for user provisioning; defaults to `KEYCLOAK_ADMIN_API_BASE_URL` |
| `PROVISIONER_UP_ADMIN_CLIENT_ID` / `..._SECRET` | Dedicated user-provisioning Keycloak Admin service client (required when enabled) |
| `PROVISIONER_UP_PARTY_CLIENT_ENABLED` | `true` activates the real Party client; defaults to `false` (stub returns `503`) |
| `PROVISIONER_UP_PARTY_SERVICE_URL` | Party Service base URL; defaults to `PARTY_SERVICE_BASE_URL` |
| `PROVISIONER_UP_PARTY_CLIENT_ID` / `..._SECRET` | Dedicated user-provisioning Party service client (required when enabled) |
| `PROVISIONER_UP_BRANCH_VALIDATION_ENABLED` | `true` activates the real Branch validation client; defaults to `false` (stub returns `503`) |
| `PROVISIONER_UP_BRANCH_SERVICE_URL` | Branch Service base URL; defaults to `BRANCH_SERVICE_BASE_URL` |
| `PROVISIONER_UP_BRANCH_CLIENT_ID` / `..._SECRET` | Dedicated user-provisioning Branch service client (required when enabled) |

For local development, copy `.env.example` to `.env` only if a local `.env` does not already exist. Replace the database password placeholder; keep seed disabled until its local credentials and Realm clients are configured. To load this shell-compatible file into the same terminal that starts the service:

```sh
set -a
. services/identity-provisioner/.env
set +a
./mvnw -f services/identity-provisioner/pom.xml spring-boot:run
```

Run this from the repository root. Maven does not load `.env` automatically. Do not source the repository-wide `.env` into this service; use the service-specific file so other services' secrets are not exported to the Provisioner process. Keep `.env` private and never commit real credentials.

### Existing realm setup (no reset)

For Retail Seed, in the already-imported `core-banking` realm, a realm administrator must configure three confidential service clients with service accounts and distinct secrets:

1. `identity-provisioner-party-seeder`: audience `party-service`; client roles `party-customer-seed-create` and `party-reference-reader`.
2. `identity-provisioner-account-seeder`: audience `account-service`; client role `account-retail-seed-create`.
3. `identity-provisioner-keycloak-admin`: assign only the `realm-management` `manage-users` role needed for user create/read/update.

For the general user-provisioning workflow, the `core-banking` realm additionally needs four confidential service-account clients (or equivalent existing clients) when the corresponding flags are enabled:

1. `user-provisioning-keycloak-admin`: `realm-management` role `manage-users` for creating/reading/updating provisioned users.
2. `user-provisioning-party`: audience `party-service`; client roles `party:create` on `party-service` and `party-reference-reader` on `party-service`.
3. `user-provisioning-branch`: audience `branch-service`; client role `branch-reference-reader` on `branch-service`.
4. A confidential client (e.g. `user-provisioning-cli` or the existing operator client) providing operator tokens with audience `identity-provisioner` and client roles `operator`/`approver` for apply/activate. Set `IDENTITY_PROVISIONER_CLI_CLIENT_ID` to that client's ID.

The Account Service's existing Party reference client separately needs `party-reference-reader`. Store all client secrets only in the ignored local `.env`, not in Realm JSON, this README, or source control. The workflow does not modify Realm JSON or existing client secrets; configure all clients above in the existing realm without resetting it.

Seed configuration is rejected unless the target marker is `local`, the realm is exactly `core-banking`, and the Keycloak, Party and Account base URLs are loopback. Keep the feature disabled for non-local environments.

Run the local sequence with the CLI after the Identity V9 migration and the three services are configured:

```sh
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar retail-seed prepare \
  --idempotency-key DEMO-CUST-001-local-01 \
  --reason "Prepare local UI customer" \
  --ticket-reference LOCAL-SEED-1001
# Use the returned roleRequestId and rolePayloadHash with approve/apply.
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar retail-seed status RUN_ID
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar retail-seed complete RUN_ID
SEED_TARGET_ENVIRONMENT=local ./deploy/local/seed-retail-transfer-test.sh RUN_ID
```

The `complete` command does not set or return credentials. It enables the user only after Party, Account, Identity and applied Role Assignment checks pass; Keycloak retains `UPDATE_PASSWORD` so the customer must replace the temporary password on first login.

The secondary-account script is local-only, refuses a non-local issuer/API URL, requires the existing completed run ID, and invokes the operator Device Authorization flow. The route and Account owner API accept no caller-selected account number or Party. This creates a persistent local test Account; cleanup is not automatic.

Run the workload from the repository root after setting those values:

```sh
./mvnw -f services/identity-provisioner/pom.xml spring-boot:run
```

PostgreSQL/Testcontainers integration tests cover the dry-run, idempotency, role and scope validation, two-person approval, assignment/revocation, audit, replay, database privilege boundaries, and immutable request/approval constraints:

```sh
./mvnw -f services/identity-provisioner/pom.xml test
```

Docker is required for the integration tests. The end-to-end Identity, browser, Keycloak, and production rollout gates remain separate.
