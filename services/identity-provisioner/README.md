# Identity Provisioner

Private Spring Boot workload for controlled, out-of-band Identity Role Assignment changes. It is separate from the read-only Identity API, the [operator CLI](../../tools/identity-provisioner-cli/README.md), and Flyway migrations. No browser endpoint, Keycloak Admin API integration, or production deployment is included.

## Current supported slice

- Actions: `ASSIGN_ROLE` and `REVOKE_ASSIGNMENT`.
- Assignments: only `SELF`, with `scopeId` equal to the active target mapping's `partyId`.
- Revocation: only an active `SELF` assignment for the selected target and Party.
- Roles: only a published Role Version of an active Role with at least one Permission, all of which must be `ACTIVE`.
- Operators and approvers: the token's issuer/subject must resolve to an active Identity mapping. An approver must differ from the requester; the requester cannot apply the approved request.
- Requests: dry-run is read-only; submission requires an idempotency key and stores an immutable canonical payload/hash. Approval is bound to the hash. Submission, approval, application and their audit records are transactional. Reapplying a completed request returns its completed result.

Mapping creation, Party linking, organization/branch scopes, disable/enable, Keycloak account management, retries for cross-system operations, and break-glass/recovery procedures remain out of scope.

## Private API

All routes are under `/internal/v1/provisioning` and require a bearer token. Health probes are the only public routes.

| Method | Path | Required client role | Purpose |
|---|---|---|---|
| `POST` | `/dry-runs` | `operator` | Validate a command without persistence |
| `POST` | `/requests` | `operator` | Submit immutable request; requires `Idempotency-Key` |
| `GET` | `/requests/{requestId}` | `operator` or `approver` | Read a known request |
| `POST` | `/requests/{requestId}/approve` | `approver` | Approve the exact submitted `payloadHash` |
| `POST` | `/requests/{requestId}/apply` | `operator` | Apply an approved request using its `payloadHash` |

Operator tokens must have audience `identity-provisioner` and the selected role in `resource_access.identity-provisioner-cli.roles`. Authority is not inferred from caller-supplied request fields. The issuer, audience, and client ID are configuration values.

An assignment command contains `action`, `targetUserId`, `roleVersionId`, `scopeType`, `scopeId`, `validFrom`, optional `expiresAt`, `reason`, and `ticketReference`. A revocation command contains `action`, `targetUserId`, `assignmentId`, `reason`, and `ticketReference`. Requests do not accept credentials, tokens, arbitrary Identity subjects, Party details, or user searches.

## Database security and migrations

The workload connects as `identity_service_provisioner`. Identity migrations V5-V7 define provisioning state, append-only audit and approval protections, transition guards, and the narrow SELECT/assignment DML grants. It cannot change Identity mappings, catalog definitions, or approval/audit records after insertion. `identity_service_app` remains unable to write assignments or provisioning state. Apply schema migrations separately as `identity_service_migrator`; the application does not run Flyway.

For fresh local databases, `deploy/local/postgres/init/10-create-service-roles.sh` creates the provisioner login and needs `IDENTITY_SERVICE_PROVISIONER_PASSWORD` in `deploy/local/.env`. Existing local database volumes are not retroactively bootstrapped by changing `.env`; apply the approved database-role bootstrap procedure before running the workload.

## Configuration and local run

Set the following environment variables to non-placeholder values. OIDC issuer and JWKS URLs must be absolute HTTPS URLs.

| Variable | Purpose |
|---|---|
| `IDENTITY_PROVISIONER_DATASOURCE_URL` | PostgreSQL JDBC URL |
| `IDENTITY_PROVISIONER_DATASOURCE_USERNAME` | Defaults to `identity_service_provisioner` |
| `IDENTITY_PROVISIONER_DATASOURCE_PASSWORD` | Provisioner database secret |
| `KEYCLOAK_ISSUER_URI` | Expected JWT `iss` |
| `KEYCLOAK_JWK_SET_URI` | Realm signing-key endpoint |
| `IDENTITY_PROVISIONER_AUDIENCE` | Required JWT audience; approved value is `identity-provisioner` |
| `IDENTITY_PROVISIONER_CLI_CLIENT_ID` | Client-role claim key; defaults to `identity-provisioner-cli` |

Run the workload from the repository root after setting those values:

```sh
./mvnw -f services/identity-provisioner/pom.xml spring-boot:run
```

PostgreSQL/Testcontainers integration tests cover the dry-run, idempotency, role and scope validation, two-person approval, assignment/revocation, audit, replay, database privilege boundaries, and immutable request/approval constraints:

```sh
./mvnw -f services/identity-provisioner/pom.xml test
```

Docker is required for the integration tests. The end-to-end Identity, browser, Keycloak, and production rollout gates remain separate.
