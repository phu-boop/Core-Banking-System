# Security Hardening Plan

**Status:** In-scope application fixes implemented and locally verified; deployment-dependent controls remain NOT VERIFIED
**Scope:** Ledger internal API authentication and Identity-authoritative Party, Account, Branch, and Transfer authorization. No new frontend application or banking feature is in scope.

## 1. Problem statement

At the audit baseline, the Ledger controller had write, reversal, and read operations but no Ledger resource-server security configuration. Account and Transfer called Ledger without an Authorization header. Party profile reads relied on JWT permissions/resource-scope claims rather than current Identity grant state. Authorization elsewhere was mixed: some customer paths resolved Identity grants, while other operations and some Transfer/Branch checks consumed service-specific JWT claims.

The plan closes verified bypasses using the delegated least-privilege scope policy. Deployment-dependent results remain NOT VERIFIED until the target deployment supplies and verifies machine clients, audiences, roles, and network policy.

## 1.1 Implementation scope

The user asked to continue the remaining in-scope findings and delegated policy decisions. This plan covers Ledger authentication, Party resource scope, and Identity-authoritative Account, Branch, and Transfer authorization. No Portal or unrelated banking feature is included. External audiences, client roles, and user assignments remain NOT VERIFIED.

## 2. Phase 0 findings and provenance

### Git/worktree baseline

- Branch: `dev`; HEAD: `8f16090`.
- The worktree was already substantially modified and staged before this task, including Account balance implementation/docs and a staged architecture edit. Preserve those changes; implementation must touch only the files listed below plus this plan/report.
- `graphify query` was run before source searches. The graph cache is also already dirty; do not restore or clean it.
- No `.env` values, credentials, private keys, or tokens were read.

### Verified in source

| Finding | Evidence |
|---|---|
| Ledger exposes journal post, reversal, journal read, balance read, and operation lookup. No `LedgerSecurityConfiguration` file was found; `LedgerController` has no principal or operation authorization check. | `LedgerController`: class mapping and methods `post`, `reverse`, `get`, `balance`, `getByOperationKey` at `services/ledger-service/src/main/java/com/banking/platform/ledger/web/LedgerController.java:20-56`; `services/ledger-service/pom.xml` has no OAuth2 resource-server dependency; file search found no Ledger security configuration. |
| Both known Ledger HTTP callers omit bearer authorization. | `HttpLedgerExecutionClient.postInternalJournal/getByOperationKey`: `services/transfer-service/src/main/java/com/banking/platform/transfer/integration/HttpLedgerExecutionClient.java:24-56`; `HttpLedgerBalanceClient.getBalance`: `services/account-service/src/main/java/com/banking/platform/account/integration/HttpLedgerBalanceClient.java:24-32`. |
| Party `GET /v1/customers/{partyId}` and `PATCH` trusted signed JWT Party permission/scope claims, so grant revocation was delayed until token expiry. | `PartyAuthorizationService.requireResourceScope` now resolves the active Identity principal and requires its `partyId` plus an exact `party:read`/`party:update SELF` grant. Stale JWT claims cannot authorize these routes. |
| Account list/read already resolved Identity; create/manage previously relied on global or legacy JWT claims. | Pre-fix behavior verified in `AccountAuthorizationService`; now create requires `account:create SELF` matching the requested/mapped Party and manage requires exact `account:manage ACCOUNT`. |
| Retail Transfer previously allowed global JWT claims to satisfy scoped account/branch checks. Corporate Transfer GET used global or `TRANSFER`-scoped JWT claims; execute lacked a permission check and refresh routes lacked local resource authorization. | Retail submit now uses Identity grants only. Corporate reads/cancel require active Identity principal plus maker ownership or `transfer:read ORGANIZATION`; refresh requires distinct restricted permissions; execute requires restricted `transfer:execute ORGANIZATION`. |
| Branch read/list/admin previously used `branch_permissions` and `branch_grants` JWT claims directly. | Branch get/list now use exact Identity `branch:read BRANCH`; creation requires the separate `branch-catalog-admin` client role. |
| Identity-authoritative authorization is accepted for the initial Account read slice, not all staff/write operations. ADR-014 preserves transitional JWT claims until each operation has a tested replacement; only active published Identity permissions are effective. | `docs/adr/ADR-013-identity-authoritative-user-authorization.md:14-43`; `docs/adr/ADR-014-role-permission-and-identity-grant-framework.md:14-31, 51-64`; `docs/database/AUTHORIZATION-DATA-DICTIONARY.md` permission status inventory. |
| A working Client Credentials/OAuth2 Authorized Client pattern exists for Account-to-Party and Corporate-to-Identity/Party. | `AccountPartyClientConfiguration` and `OidcPartyReferenceClient` under `services/account-service/src/main/java/com/banking/platform/account/`; Corporate counterparts under `services/corporate-service/src/main/java/com/banking/platform/corporate/`. |
| Existing Party tests cover authentication, permission-denied writes, and private reference role enforcement, but do not test GET/PATCH cross-Party scope. Ledger integration tests call all endpoints without authentication. | `PartyEndpointIntegrationTests` and `LedgerEndpointIntegrationTests` under corresponding `src/test/java/.../web/`. |

### Deployment/runtime evidence and limits

- `deploy/local/docker-compose.yml` runs PostgreSQL, Keycloak, Kafka, and Kafka UI; it does not run the Java Ledger/Party services. Docker Compose default networking therefore does not demonstrate Ledger API exposure or isolation.
- Local Kubernetes Ledger and Party Services are `ClusterIP` (`deploy/kubernetes/local/ledger-service.yaml:61-71`, `party-service.yaml:66-76`). No Ingress or NetworkPolicy manifest was found under `deploy/`.
- `ClusterIP` and private DNS are defense-in-depth only. They are not a substitute for Ledger caller authentication. Actual cluster routing, production ingress, firewall/network policy, and Keycloak machine-client grants are **NOT VERIFIED**.
- The local realm export contains `core-banking-web`, `corporate-party-client`, `transfer-corporate-client`, and `identity-provisioner-cli`; no dedicated Account/Transfer-to-Ledger client is present in the inspected export. Do not add a secret to the export. Runtime client provisioning is a deployment prerequisite.

## 3. Root causes and impact

### P0 — Ledger

- **Root cause:** Internal route naming was treated as if it were an authorization boundary; Ledger has no resource-server security chain, while both current callers send unauthenticated HTTP requests.
- **Impact:** Any network-reachable caller could potentially post/reverse journals or read financial data. Reachability is not verified; the financial impact is critical if an untrusted caller can reach the service.

### P1 — Party object-level access

- **Root cause:** Controller permission checks authorize an action category but do not bind the caller to the requested Party ID.
- **Impact:** Previously issued Party permission/scope claims remained usable until token expiry, even after Identity grant revocation. An unbound permission also risked cross-Party access.
- **Policy:** Party read/update are self-only for now: current Identity `partyId` must match the requested Party and the current grant must be exact `SELF`. No unsupported `PARTY` scope or staff-wide access is introduced.

### P1 — Authorization consistency

- **Root cause:** Migration to Identity grants was intentionally limited by ADR-013/014, leaving Account write, Branch, and Transfer checks on JWT claim conventions.
- **Impact:** Multiple authorization sources could disagree; global and resource claims were not bound to Identity state or exact owner-resource metadata.
- **Constraint:** Activate only permissions whose owner-service checks and regression tests are present. V11 aborts if matching legacy grants or active assignments exist. It publishes no Role Versions and creates no user assignments.

## 4. Proposed solution

### P0 — Secure each Ledger operation with service identity

1. Add Spring OAuth2 resource-server JWT validation to Ledger: configured issuer/JWK and Ledger audience; fail startup or reject requests when required security configuration is absent/invalid.
2. Require Ledger client roles for each operation; use the existing `resource_access` client-role pattern:
   - journal post: `ledger-journal-writer`;
   - reversal: `ledger-journal-reverser`;
   - journal read: `ledger-journal-reader`;
   - balance read: `ledger-balance-reader`;
   - operation lookup: `ledger-journal-reader`.
3. Use Client Credentials from Account for balance reads and Transfer for posting/operation lookup. Keep credentials externalized and fail closed. Add no client secret or token to source, logs, or realm export.
4. Require the Ledger base URL to be HTTPS. Allow HTTP only through explicit local configuration; production profile disables it.
5. Account's service identity needs `ledger-balance-reader`; Transfer needs `ledger-journal-writer` and `ledger-journal-reader`; reversal remains reserved for a separately approved service identity. Provision the Ledger audience and these client roles in the identity provider before runtime calls are enabled.
6. Keep route paths and request/response DTOs unchanged. Authentication is added to existing internal operations.

### P1 — Party resource authorization

1. Resolve the current active Identity principal using the end-user bearer token; fail closed on inactive mapping, missing grant, or Identity outage.
2. Require `principal.partyId` to equal the requested Party ID and require the operation's exact `SELF` grant with that Party ID as scope. Do not treat JWT permission/scope claims as current grant state.
3. Apply this check to both reads and updates. Remove the JWT-claim method-security gate from these endpoints so it cannot substitute for the live Identity grant.
4. Guard activation of `party:read` and `party:update` with V12; abort if matching legacy grants or active Role Assignments exist. No Role Version is published and no user assignment is created.
5. Do not add an implicit global scope or unsupported `PARTY` scope. Staff access remains deferred pending a separately approved resource-scope policy.

### P1 — Account / Transfer / Branch alignment

1. For Retail Transfer submit, remove global Account/Branch JWT-claim fallback from the resource checks. Keep `transfer:submit SELF` and exact Account/Branch scope grants from the already-resolved Identity principal as the authority for this customer flow.
2. Limit Account creation to `account:create SELF` matching the requested Party to the active Identity-mapped Party; require `account:manage ACCOUNT` for the exact account UUID on block/unblock. Preserve the retail-seed client-role path. Teller-created-for-customer behavior remains deferred without authoritative Party-to-Branch ownership.
3. Use exact Identity `branch:read BRANCH` grants for Branch get/list. Require `branch-catalog-admin` under the Branch Service client role for catalog creation; do not infer global/read-all access.
4. Require active Identity principal for Transfer reads; allow maker ownership or `transfer:read ORGANIZATION` matching stored `organizationId`. Retail internal read/reconcile is submitter-only.
5. Require `transfer:approval:refresh ORGANIZATION` for approval refresh and `payment:reconcile ORGANIZATION` for payment refresh. `transfer:read` alone must never trigger either state-changing operation. Both permissions remain RESTRICTED until a controlled workflow exists.
6. Require `transfer:execute ORGANIZATION` before execution. Keep the permission RESTRICTED and deny via generic Identity resolution until a separate controlled financial workflow is approved.
7. Activate only `account:create`, `account:manage`, and `transfer:read` through guarded Identity V11, `party:read/update` through guarded V12, and register the restricted approval refresh permission in V13. Publish no Role Versions and create no user assignments.

## 5. Planned file changes

### Production code/configuration

- `services/ledger-service/pom.xml`
- Add `services/ledger-service/src/main/java/com/banking/platform/ledger/config/LedgerSecurityConfiguration.java`
- Add `services/ledger-service/src/main/java/com/banking/platform/ledger/config/LedgerSecurityProperties.java` and update `services/ledger-service/src/main/resources/application.yml`
- `services/account-service/src/main/resources/application.yml`, `AccountLedgerClientConfiguration`, and `HttpLedgerBalanceClient`
- `services/transfer-service/src/main/resources/application.yml`, `TransferLedgerClientConfiguration`, and `HttpLedgerExecutionClient`
- `deploy/local/.env.example`, local Kubernetes ConfigMap/deployments, and `deploy/kubernetes/README.md` for external client-credential references (no secret values)
- `services/party-service/src/main/java/com/banking/platform/party/web/PartyController.java`
- Add `services/party-service/src/main/java/com/banking/platform/party/application/PartyAuthorizationService.java`
- Add bounded Party Identity client/configuration/models, Identity outage mapping, and local/production URL settings
- `services/account-service/src/main/java/com/banking/platform/account/application/AccountAuthorizationService.java` and related Identity URL validation
- `services/branch-service/src/main/java/com/banking/platform/branch/application/BranchAuthorizationService.java` and new bounded Identity client/configuration
- `services/transfer-service/src/main/java/com/banking/platform/transfer/application/ChannelAuthorizationService.java`, `TransferController.java`, and bounded Identity client/configuration
- `services/transfer-service/src/main/java/com/banking/platform/transfer/config/TransferLedgerClientProperties.java` and its URL validation/tests
- Add `services/identity-service/src/main/resources/db/migration/V11__activate_scoped_account_and_transfer_permissions.sql`
- Add `services/identity-service/src/main/resources/db/migration/V12__activate_self_scoped_party_permissions.sql`
- Add `services/identity-service/src/main/resources/db/migration/V13__register_restricted_transfer_refresh_permissions.sql`
- `docs/architecture/BANKING_ARCHITECTURE.md`, ADR-014, authorization data dictionary, migration plan, and final report.
- `docs/api/API-CONTRACTS.md` only to document newly required internal bearer authentication and role requirements; no route/body changes.

### Regression tests

- Ledger endpoint security integration tests: anonymous denial, wrong operation role denial, and valid role per operation; validator unit tests cover issuer/audience.
- Account Ledger client tests: service bearer token attached; missing token fails without issuing an anonymous request.
- Transfer Ledger client tests: journal and operation lookup carry service token; missing token fails closed; Ledger 401/403 becomes an unresolved service outcome; HTTP base URLs are rejected unless explicitly enabled.
- Party endpoint integration tests: exact current Identity `SELF` grant allows; stale JWT-only grant, missing/wrong grant, wrong mapped Party, and Identity outage deny/fail closed; verify denied update does not mutate data.
- Account/Branch/Transfer authorization tests: JWT global/scoped claims cannot substitute for Identity grants; exact Party/account/branch/organization scopes allow; invalid Identity state/outage fails closed.
- Transfer controller tests: read grants cannot invoke state-changing refresh routes; each refresh requires its distinct exact organization-scoped permission; execute remains denied without the RESTRICTED exact organization grant.
- Identity migration integration test: V11/V12/V13 permission statuses follow their guards, execution/refresh permissions remain RESTRICTED, and no assignments are seeded.
- Existing Account ownership, Branch out-of-scope, Identity audience/grant tests remain green.

## 6. Database and compatibility

- **Database migration:** additive V11/V12 update permission catalog statuses only after aborting when matching legacy grants or active Role Assignments exist; V13 registers the separate approval-refresh permission as RESTRICTED. No business records, grant rows, Role Versions, or assignments are modified; no new scope type is added.
- **HTTP route/body compatibility:** unchanged. Unauthorized requests now return 401/403 instead of reaching Ledger or Party data.
- **Caller compatibility:** Account, Branch, Party, and Transfer forward the end-user bearer token to Identity; it must carry both Identity and resource-service audiences. Account and Transfer acquire Ledger-audience service tokens using dedicated Client Credentials registrations. Keycloak provisioning and secrets remain external prerequisites.
- **Transport compatibility:** HTTPS is required for Transfer→Ledger by default; local HTTP requires explicit local configuration. The actual production URL/TLS endpoint remains NOT VERIFIED.
- **JWT compatibility:** Party GET/PATCH now require current Identity grants and a mapped-Party `SELF` scope; JWT Party grants alone are denied. Account create/manage, Branch read/list, and corporate Transfer read also reject legacy JWT permission claims. Existing users without Identity grants are denied until scoped access is provisioned. No broad scope is invented.
- **Behavioral risk:** A misconfigured service client can cause Ledger requests to fail. Transfer must retain existing unresolved/processing behavior on transport/authentication failure and must never manufacture a posted/failed journal outcome.

## 7. Rollback strategy

- Roll back Account/Transfer/Party authorization changes only with a reviewed code rollback and documented impact; do not revert Ledger to an unauthenticated listener on a network reachable by untrusted callers.
- If machine-client provisioning is incomplete, keep Ledger authenticated and fail closed; restore business availability only after provisioning/fixing the service identities, or isolate Ledger behind an independently verified private boundary while retaining application auth.
- V11 permission status rollback requires verifying no matching grants or assignments have been provisioned; do not directly alter production grants or published Role Versions.
- V12 permission status rollback requires the same check for `party:read` and `party:update`; no legacy grant rows or assignments may be deleted as part of rollback.
- V13 adds only a RESTRICTED permission. Roll back its migration only after checking no role-version references or external provisioning depends on the code.
- Preserve the pre-existing Git changes and stage only task-owned files. Do not reset, stash, or checkout the worktree.

## 8. Acceptance criteria

1. Every Ledger endpoint rejects anonymous callers and requires the role assigned to that operation.
2. Wrong audience/issuer, missing role, wrong role, or failed service-token acquisition cannot perform or read Ledger operations.
3. Account and Transfer send machine bearer tokens to Ledger; no anonymous fallback exists.
4. Party GET/PATCH allow only a current Identity principal whose mapped Party equals the resource and whose active `SELF` grant matches the operation; stale JWT claims and Identity outages cannot authorize access.
5. Account create/manage, Branch read/list, and corporate Transfer read use exact Identity scopes; legacy JWT claims alone cannot bypass them.
6. Retail Transfer scoped Identity grants remain sufficient; execution and state-changing refresh fail closed without their separate restricted organization-scoped permissions.
7. Transfer Ledger base URL rejects HTTP by default and accepts it only when explicitly enabled for local development.
8. All affected modules compile; targeted unit/integration suites run and pass.
9. No route/request/response DTO or database schema changes are introduced.
10. Unverified Keycloak/cluster/production provisioning is explicitly reported NOT VERIFIED.

## 9. Implementation order and dependencies

| Order | Work item | Dependency / gate |
|---:|---|---|
| 1 | Add Ledger JWT security and per-operation role enforcement plus endpoint tests. | Required issuer/JWK/audience config; tests use synthetic JWTs. |
| 2 | Wire Account and Transfer Client Credentials callers and client tests. | Reuse existing OAuth2 authorized-client pattern; deployment client IDs/secrets/roles remain external prerequisites. |
| 3 | Move Party read/update to live Identity principal and exact self-scoped grants; add V12 and regression tests. | `SELF` is supported; V12 must pass legacy-grant/assignment guards. |
| 4 | Remove Retail Transfer global-claim fallback where scoped Identity grants are required; add regression tests. | Existing Identity principal lookup and grant semantics. |
| 5 | Run module suites, review API compatibility/diff, refresh graph, update docs and final report. | Prior changes and generated graph artifacts must be preserved. |

### Execution result

- Implemented: Ledger issuer/JWK/audience validation; operation-specific client-role enforcement; Client Credentials for Account and Transfer; Kubernetes secret references and environment examples; internal API/security documentation; endpoint, validator, and caller regression tests.
- Implemented: Party GET/PATCH resolve current Identity state; the mapped Party and exact `SELF` grant must match. V12 activates Party read/update permissions behind legacy-data guards; no assignments are created.
- Implemented: Account create/manage, Branch read/list, corporate Transfer read, and Party read/update use current Identity state and exact scopes. Transfer refresh requires separate restricted permissions rather than `transfer:read`.
- Implemented: Branch creation requires the dedicated client role; Transfer execution requires restricted `transfer:execute ORGANIZATION`; Retail internal read/reconcile is submitter-only.
- Implemented: V11 permission activation migration aborts on matching legacy grants or active assignments and creates no Role Version or user assignment.
- Implemented: V11/V12 permission activation migrations abort on matching legacy grants or active assignments; V13 registers approval refresh as RESTRICTED. None creates a Role Version or user assignment.
- Implemented: Transfer Ledger base URL is validated; HTTPS is required unless explicit local HTTP is enabled.
- Verified locally: all six security-related modules pass 161 tests; the local Kubernetes overlay renders successfully. Unstaged `git diff --check` passes.
- NOT VERIFIED: Keycloak clients/secrets/role assignments, generated token audiences, production network reachability, and deployment runtime behavior.
- NOT VERIFIED: Keycloak dual-audience tokens, `branch-catalog-admin` assignment, Identity TLS endpoint reachability, approved user Role Versions/assignments, Ledger machine-client provisioning, and production network policy.
- NOT VERIFIED: Production Transfer→Ledger TLS endpoint and runtime configuration.

## 10. Questions / deployment checks left open

- Which deployment operator provisions the `account-service` and `transfer-service` Ledger clients, Ledger audience, client roles, and secret delivery? The code should be fail-closed until this exists.
- Which production network policies/ingress paths expose Ledger and Party? Static local manifests show ClusterIP only; production state is not verified.
- Which staff roles require cross-Party read/update, and who approves the least-privilege Party scope grants? The implementation deliberately does not invent a global Party permission.
- Which realm administrator provisions the Branch Service client role and the required Identity audiences/least-privilege user assignments? No user assignment is seeded.
- Which HTTPS Ledger endpoint should Transfer use in production? Source validation is implemented, but production TLS is NOT VERIFIED.
- Keep Transfer execute denied until its controlled financial workflow and approval boundary are separately designed and verified.
- The selected authorization policy, guarded permission lifecycle, and remaining cutover gates are tracked in [Identity Authorization Migration Plan](./IDENTITY-AUTHORIZATION-MIGRATION-PLAN.md).
