# Security Hardening Report

**Status:** Selected Party, Transfer refresh, and Transfer→Ledger transport findings fixed in source and locally verified. Production deployment controls remain NOT VERIFIED.
**Scope:** No frontend application, Admin Portal, Teller Portal, or unrelated banking feature work.

## 1. Executive summary

Ledger endpoints now require a validated bearer token with the configured issuer and `ledger-service` audience. Each operation requires its corresponding Ledger client role. Account balance reads and Transfer journal operations use dedicated OAuth2 Client Credentials registrations; neither client falls back to anonymous calls. Transfer treats Ledger authentication failures as unresolved/processing rather than reporting a false financial rejection.

Party GET/PATCH now resolve the current Identity principal and require its mapped Party plus an exact `SELF` grant matching the operation and Party ID; stale JWT grants no longer authorize those operations. Account create/manage, Branch read/list, and corporate Transfer read use exact Identity grants and fail closed. Branch creation is restricted to a dedicated Branch Service client role. Approval/payment refresh require separate restricted organization-scoped permissions; `transfer:read` alone cannot trigger status/audit mutations. Transfer's Ledger URL now requires HTTPS unless explicit local HTTP is enabled. Production TLS configuration remains NOT VERIFIED.

Automated tests passed for Account, Branch, Identity, Ledger, Party, and Transfer modules. Keycloak client provisioning, audience/role assignment, and deployed network reachability remain **NOT VERIFIED**.

## 2. Findings

| # | Severity | File / lines | Finding | Evidence/status |
|---|---|---|---|---|
| 1 | 🟠 HIGH | `services/ledger-service/src/main/java/com/banking/platform/ledger/web/LedgerController.java` | Ledger journal post, reversal, read, and balance routes lacked authentication and per-operation authorization. | Verified in source. Remediated with JWT validation and operation-specific client roles. |
| 2 | 🟡 MEDIUM | `services/party-service/src/main/java/com/banking/platform/party/application/PartyAuthorizationService.java` | Party GET/PATCH trusted signed JWT Party grants, so revocation could remain ineffective until token expiry. | Verified in source. Remediated with current Identity principal lookup, exact mapped-Party `SELF` grants, guarded permission activation, and regression tests. |
| 3 | 🟡 MEDIUM | `services/transfer-service/src/main/java/com/banking/platform/transfer/web/TransferController.java` | Transfer GET did not invoke resource-level read authorization. | Verified in source. Remediated with submitter ownership or existing transfer-read permission checks and regression tests. |
| 4 | 🟡 MEDIUM | `services/transfer-service/src/main/java/com/banking/platform/transfer/application/ChannelAuthorizationService.java` | Retail Transfer allowed global JWT Account/Branch claims to substitute for Identity resource-scope grants. | Verified in source. Remediated for Retail Transfer submit; regression test confirms global claims alone are denied. |
| 5 | 🟡 MEDIUM | `services/account-service/src/main/java/com/banking/platform/account/application/AccountAuthorizationService.java` | Account create/manage accepted global or legacy JWT claims and did not verify Identity Party/account scopes. | Verified in source. Remediated with `account:create SELF` bound to mapped Party and exact `account:manage ACCOUNT`. |
| 6 | 🟡 MEDIUM | `services/branch-service/src/main/java/com/banking/platform/branch/application/BranchAuthorizationService.java` | Branch read/list used global or scoped JWT claims; Branch create used a global permission claim. | Verified in source. Remediated with exact Identity `branch:read BRANCH` and dedicated `branch-catalog-admin` client role. |
| 7 | 🟠 HIGH | `services/transfer-service/src/main/java/com/banking/platform/transfer/web/TransferController.java` | Execute changed transfer state after only checking `APPROVED`. | Verified in original source. Remediated by requiring restricted `transfer:execute ORGANIZATION` before mutation; generic Identity resolution still denies execution. |
| 8 | 🟡 MEDIUM | `services/transfer-service/src/main/java/com/banking/platform/transfer/web/TransferController.java` | Approval/payment refresh used read authorization despite updating status and audit state. | Confirmed in source review. Remediated with distinct `transfer:approval:refresh ORGANIZATION` and `payment:reconcile ORGANIZATION` checks; both remain RESTRICTED and are not issued by generic Identity resolution. |
| 9 | 🟡 MEDIUM | `services/transfer-service/src/main/java/com/banking/platform/transfer/config/TransferLedgerClientProperties.java` | Transfer accepted an HTTP Ledger URL without an explicit local override. | Confirmed in source review. Remediated by requiring HTTPS by default and validating URL structure; local HTTP is explicitly configured. Actual production TLS endpoint remains NOT VERIFIED. |

No JWT `*_permissions` or `*_grants` fallback remains for the migrated Account create/manage, Branch read/list, corporate Transfer read, or execution paths. Operational access remains dependent on external Identity/Keycloak provisioning.

## 3. Root cause

- Ledger's `/internal` path and private networking were treated as implicit trust boundaries; Ledger had no resource-server security chain, and callers sent no service credentials.
- Party JWT grants were trusted as current authorization, delaying revocation until token expiry.
- Transfer refresh endpoints previously reused read access for approval/payment status mutations; distinct restricted permissions are now required.
- Transfer Ledger client URL now rejects HTTP unless explicitly enabled; production configuration was not inspected at runtime.
- Retail Transfer validated Identity grants but also accepted global JWT Account/Branch claims for resource checks.
- Account/Branch legacy claims and scope semantics differed from the Identity grant model; no authoritative Party-to-Branch relationship was available for broad staff operations.

## 4. Changes implemented

- Added stateless Ledger JWT resource-server security with issuer, JWK-set, audience, and nonblank-subject validation.
- Enforced roles per operation:
  - `ledger-journal-writer`: post journal.
  - `ledger-journal-reverser`: reverse journal.
  - `ledger-journal-reader`: read journal and operation status.
  - `ledger-balance-reader`: read account balance.
- Added Account and Transfer Client Credentials registrations and attached their bearer tokens to Ledger requests.
- Ensured missing service tokens fail closed. Transfer maps Ledger 401/403 and token-acquisition failures to its existing unresolved/processing behavior.
- Added a bounded, fail-closed Party Identity client. GET/PATCH require a current active principal whose mapped Party equals the resource and an exact `party:read SELF` or `party:update SELF` grant. JWT Party grants alone are denied.
- Added guarded Identity V12 migration to activate `party:read` and `party:update` only when matching legacy grants and active assignments are absent. It publishes no Role Version and creates no user assignment.
- Approval/payment refresh now require separate `transfer:approval:refresh ORGANIZATION` and `payment:reconcile ORGANIZATION` grants; V13 registers the former as RESTRICTED and the latter remains RESTRICTED.
- Transfer Ledger base URL validation now requires HTTPS by default and rejects embedded credentials, query, and fragment. HTTP is accepted only when the explicit local setting is enabled; production profile disables it.
- Account create now requires the Identity principal Party to equal the requested Party and `account:create SELF`; block/unblock requires `account:manage ACCOUNT` for the exact account ID.
- Branch get/list require active Identity `branch:read BRANCH` grants. Branch creation requires `branch-catalog-admin` in `resource_access.branch-service.roles`, not a broad user claim.
- Corporate Transfer GET and read-gated cancel require active Identity principal plus maker ownership or `transfer:read ORGANIZATION` matching the persisted organization ID. Approval/payment refresh require their distinct restricted organization-scoped grants. Retail internal read/reconcile requires the submitting principal.
- Transfer execution requires `transfer:execute ORGANIZATION` before service mutation. The permission remains RESTRICTED and generic Identity resolution does not grant it.
- Hardened Account, Branch, and Transfer Identity URL validation; only explicit local profiles can use HTTP, and then only loopback hosts. All Identity lookups have bounded timeouts and fail closed.
- Added guarded Identity V11 migration to activate `account:create`, `account:manage`, and `transfer:read` only if no matching legacy grants or active Role Assignments exist. No Role Version was published and no user assignment was created.
- Removed global JWT Account/Branch permission fallback from Retail Transfer submit. Exact scoped Identity grants are now required for both Accounts and the processing Branch.
- Added local environment examples, Kubernetes references to externally provisioned Secrets, and Keycloak role/audience provisioning documentation. No secret values were added.
- Documented the internal Ledger authentication/role contract in the API and architecture documentation.
- No routes or request/response DTOs were changed. V11 updates only permission lifecycle rows; no business data, grant rows, Role Versions, or assignments are modified.

## 5. Files changed

- Ledger: `pom.xml`, `LedgerController.java`, `application.yml`; added `LedgerSecurityConfiguration.java`, `LedgerSecurityProperties.java`, and focused tests.
- Account: `AccountAuthorizationService.java`, `IdentityClientProperties.java`, `AccountController.java`, tests, plus prior Account-Ledger client files.
- Branch: `BranchAuthorizationService.java`, new bounded Identity client/properties/models, exception mapping, local config, and tests.
- Party: Identity-backed authorization, URL configuration, client/models/error mapping, integration and client tests; added guarded Identity V12.
- Transfer: `ChannelAuthorizationService.java`, `TransferController.java`, bounded Identity client/configuration, error mapping, authorization/endpoint tests, plus prior Transfer-Ledger client files.
- Identity: guarded V11/V12/V13 permission lifecycle migrations and migration integration test.
- Deployment/docs: local `.env.example`, local Kubernetes ConfigMap/deployments, Kubernetes README, API contracts, banking architecture, ADR-014, authorization data dictionary, migration plan, and this report.

## 6. Security decisions

- `ledger-service` is the required JWT audience. The Ledger converter accepts only roles under Keycloak's `resource_access.ledger-service.roles`.
- Account requires `ledger-balance-reader`; Transfer requires `ledger-journal-writer` and `ledger-journal-reader`. Reversal remains restricted to a separately approved identity.
- Issuer/JWK/audience configuration is required; HTTP issuer/JWK URLs are allowed only when `LOCAL_DEV_ALLOW_HTTP=true`.
- Transfer must not treat a service-authentication failure as proof that a customer transfer was financially rejected.
- Transfer Ledger URL uses HTTPS by default; local HTTP requires explicit local configuration. Production runtime TLS remains NOT VERIFIED.
- Party GET/PATCH require current Identity grants and a `SELF` scope matching both the requested Party and Identity-mapped Party. No `PARTY` or global scope is introduced; staff cross-Party access remains deferred.
- Account creation is limited to the mapped Party (`SELF`); staff-created-for-customer behavior is deferred pending authoritative Party/Branch ownership data.
- Account block/unblock requires an exact `ACCOUNT` scope. Branch visibility uses enumerated `BRANCH` grants; Branch catalog creation requires a separate client role.
- Corporate Transfer reads use maker ownership or exact `ORGANIZATION` scope. Retail internal reads/reconcile are maker-only. Generic Identity cannot grant restricted execution, so execute remains denied.
- V11/V12 abort rather than activating stale legacy authorization records; V13 registers approval refresh as RESTRICTED. No user assignment or Role Version publication is part of these migrations.

## 7. Tests and validation

Commands:

```text
./mvnw -pl services/account-service,services/branch-service,services/identity-service,services/ledger-service,services/party-service,services/transfer-service test
```

| Module | Tests | Result |
|---|---:|---|
| Account | 42 | PASS |
| Branch | 14 | PASS |
| Identity | 31 | PASS |
| Ledger | 11 | PASS |
| Party | 13 | PASS |
| Transfer | 50 | PASS |
| **Total** | **161** | **PASS** |

- Ledger integration tests cover anonymous denial, wrong-role denial, and authorized post/reversal/read/balance behavior.
- Ledger validator tests cover accepted issuer/audience and rejection of incorrect issuer/audience.
- Account/Transfer client tests verify bearer-token forwarding and fail-closed behavior when a token is unavailable.
- Transfer client tests verify Ledger 403 is represented as an unavailable service outcome.
- Party integration tests verify current Identity `SELF` grant allow/deny, stale JWT grant denial, wrong mapped Party denial, Identity outage behavior, and no mutation on denied updates.
- Transfer tests verify active maker, exact organization grant, wrong/missing scope denial, rejection of legacy global/TRANSFER claims, restricted execute denial before state mutation, and denial of refresh with a read grant alone while the transfer record and audit count remain unchanged. Dedicated permission checks are covered separately.
- Transfer Ledger configuration tests verify HTTPS acceptance, default HTTP rejection, and explicit local HTTP acceptance.
- Branch tests verify exact Identity branch scopes, denied JWT claim fallback, client-role creation, and Identity outage returns 503.
- Account tests verify exact SELF/account grant checks, legacy claim bypass denial, loopback-only local HTTP, and remote HTTP/credential/query rejection.
- Identity integration tests verify V11/V12 permission activation, V13 restricted refresh status, restricted execution/payment reconciliation status, and no seeded Role Assignments.
- The final six-module Maven run completed successfully (`BUILD SUCCESS`, 161 tests, no failures/errors/skips).
- `kubectl kustomize deploy/kubernetes/local` rendered successfully.
- No production database was accessed. The V11 migration is exercised only through the disposable Identity Testcontainers database in the test suite; it is additive and guarded.

## 8. Tests not run

- No live Keycloak Client Credentials request was run.
- No end-to-end Account→Ledger or Transfer→Ledger request was run against deployed services.
- No runtime/production ingress, network policy, or service reachability test was run.
- No live multi-service e2e test was run against deployed Identity, Party, Transfer, and Ledger services.

## 9. Git diff summary

Security-specific changes are limited to Ledger security, its existing callers, Party and Transfer authorization, their tests, local deployment wiring, and directly related documentation. The knowledge graph was refreshed as required. No commit was created. The worktree already contained staged Account balance work and other user changes before this task; those were preserved and remain present. Unstaged changes pass `git diff --check`. `git diff --cached --check` reports trailing whitespace in pre-existing staged files (`BANKING_ARCHITECTURE.md`, the retail-balance runtime report, and the retail-balance feature spec); those unrelated lines were left untouched.

## 10. Remaining risks

- Unprovisioned clients, audience mappers, or role grants will cause Ledger calls to fail closed. Transfer will remain `PROCESSING` until reconciliation can verify the outcome.
- Reversal authorization is coded but no runtime caller/client is provisioned.
- The dedicated client IDs and secrets referenced by the Kubernetes overlay must be created outside the repository.
- Account create/manage, Branch read/list, corporate Transfer read, and Transfer execute no longer accept legacy global/scoped JWT permission claims as authorization.
- Existing Role Versions remain DRAFT where their scope semantics do not match the selected policy; no user assignments were created. Legitimate non-maker staff access therefore depends on separately governed provisioning and is NOT VERIFIED.
- Party GET/PATCH now require current `SELF` grants and an exact Identity Party mapping. Staff cross-Party access is intentionally not enabled; user assignments and dual-audience provisioning are NOT VERIFIED.
- Transfer approval/payment refresh is denied to ordinary readers and remains unavailable until a separately controlled workflow can issue restricted permissions.
- Production's configured Ledger URL, certificate validation, and network path remain NOT VERIFIED.

## 11. Deployment/production checks

Before enabling these paths, provision and verify the end-user dual audiences (`identity-service` plus the resource service), Identity TLS endpoint, Party `SELF` Role Versions and assignments, `branch-catalog-admin` Keycloak client role, approved Account/Organization Role Versions and assignments, Account/Transfer Ledger confidential clients, `ledger-service` audience mapper, and documented Ledger client roles. Confirm the Transfer Ledger URL uses HTTPS and deployed network paths do not expose Ledger beyond approved workloads. These are **NOT VERIFIED** from local source/manifests alone.

## 12. Recommended next phase

Provision and verify service clients, dual audiences, `branch-catalog-admin`, user Role Versions/assignments, and Party scopes in staging. Keep Transfer execution denied until a separately controlled financial workflow is approved and tested. A separate Identity Authorization Migration Plan is referenced as `docs/plans/IDENTITY-AUTHORIZATION-MIGRATION-PLAN.md`, but that file is absent from this repository; the rollout gates therefore remain UNVERIFIED.
