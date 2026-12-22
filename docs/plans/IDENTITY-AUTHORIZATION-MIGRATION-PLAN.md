# Identity Authorization Migration Plan

**Status:** Authorization implementation and local verification complete under the user's delegated decision authority; deployment provisioning remains NOT VERIFIED
**Scope:** Migrate Party, Account, Branch, and Transfer user authorization from service-specific JWT claims to Identity grants. Policy choices below were made under the user's delegated authority. No user Role Assignments or runtime provisioning are performed here.

## 1. Problem statement

Authorization is split between Identity grants and service-specific claims in authenticated JWTs. Account read and Retail Transfer submission already resolve the caller through Identity, but Party read/update, Account create/manage, Branch operations, and non-owner Transfer reads had relied on JWT claims. Identity's permission catalog marks some operations `PENDING_IMPLEMENTATION`, the corresponding role versions are `DRAFT`, and no user Role Assignment is seeded. Removing the claims before grants are provisioned can deny legitimate callers; activating permissions without an approved scope and assignment policy could expand access.

The migration must make Identity the authorization source for each approved user operation while keeping resource ownership and isolation checks in the owning service. Every operation must fail closed on missing, inactive, expired, wrong-scope, or unavailable Identity authorization. Do not use global or wildcard scope unless a separate architecture decision explicitly adds and governs one.

## 2. Verified pre-implementation state

| Area | Source evidence | Behavior before this implementation / migration constraint |
|---|---|---|
| Account create | `AccountController.create` calls `AccountAuthorizationService.requireCreate` (`services/account-service/src/main/java/com/banking/platform/account/web/AccountController.java:39-46`); `requireCreate` checks `account_permissions` (`AccountAuthorizationService.java:21-24,66-69`). | The request is `{partyId, accountNumber}` (`CreateAccountRequest.java:5`); it contains no branch identifier. Selected policy: create only for the active mapped Party with `account:create SELF` matching that Party. Teller-created-for-customer accounts remain unavailable until a separate authoritative branch/resource contract is approved. |
| Account read | `AccountAuthorizationService.requireRead/requireList` resolves `/v1/identity/me` and enforces `account:read SELF` against the Party owner (`AccountAuthorizationService.java:33-56`). | This is the established pattern to preserve. Account's Identity client has 2-second connect and 3-second read timeouts and fails closed on invalid/unavailable responses (`IdentityPrincipalClient.java:24-39,44-62`). |
| Account manage | Block/unblock call `requireManage` (`AccountController.java:77-90`); the method accepts global `account:manage`, an `ACCOUNT` claim, or `party:self` under a `PARTY` claim (`AccountAuthorizationService.java:58-104`). | Selected policy: block/unblock requires `account:manage ACCOUNT` for the exact account UUID. No global or `PARTY` fallback. Branch-wide management is not granted because Account responses do not contain authoritative branch ownership. |
| Party read/update | `PartyController.get/update` used JWT permission and Party scope claims; these could outlive grant revocation until token expiry. | Selected policy: resolve current Identity principal and require exact `party:read`/`party:update SELF` with both principal `partyId` and requested Party ID equal. No `PARTY` scope or staff-wide access. |
| Branch create/read/list | `BranchService.create/get/list` delegates to `BranchAuthorizationService` (`services/branch-service/src/main/java/com/banking/platform/branch/application/BranchService.java:32-66`). The authorization service uses global `branch:admin` / `branch:read` or scoped `branch:read BRANCH` JWT claims (`BranchAuthorizationService.java:15-59`). | Selected policy: reads/lists use exact Identity `branch:read BRANCH` grants; creation uses a separate `branch-catalog-admin` client role because a not-yet-created Branch cannot scope its own creation. No read-all/global claim path. |
| Retail Transfer submit | `ChannelAuthorizationService.requireRetailSubmit` resolves Identity and checks `transfer:submit SELF`, `account:read/manage ACCOUNT`, and `branch:read/manage BRANCH` (`services/transfer-service/src/main/java/com/banking/platform/transfer/application/ChannelAuthorizationService.java:27-67,78-103`). | This slice is already Identity-backed and must remain the reference behavior. Scope IDs must be separately verified as required by the authorization data dictionary. |
| Transfer read | Public GET invokes `requireTransferRead` after loading the transfer (`TransferController.get`, `services/transfer-service/src/main/java/com/banking/platform/transfer/web/TransferController.java:74-80`). The check allows the maker, global `transfer:read`, or a `TRANSFER`-scoped JWT claim (`ChannelAuthorizationService.java:70-76,105-120`). | Selected policy: require an active Identity principal; preserve maker ownership; other corporate readers require `transfer:read ORGANIZATION` matching the record's `organizationId`. Retail internal GET/reconcile are maker-only. |
| Transfer refresh | Approval/payment refresh called status-changing services after only `transfer:read` authorization (`TransferController.refresh/refreshPayment`; `ApprovalEnforcedTransferService.refreshApproval/refreshPayment`). | Require distinct `transfer:approval:refresh ORGANIZATION` and `payment:reconcile ORGANIZATION` permissions. Both are RESTRICTED; the generic resolver does not issue them, so read grants cannot initiate a refresh. |
| Transfer execute | `TransferController.execute` calls `requestExecution`; the service checks transfer state but has no caller permission check (`TransferController.java:100-104`, `ApprovalEnforcedTransferService.java:149-162`). | The catalog classifies `transfer:execute` as `RESTRICTED`. Selected policy: gate execution on that exact Identity permission and `ORGANIZATION` scope; the generic role resolver will not return it, so execution remains denied until a separately approved controlled workflow exists. |
| Identity grant contract | `/v1/identity/me` resolves an active issuer/subject mapping and returns active grants (`IdentityPrincipalController.currentPrincipal`, `IdentityPrincipalService.resolve`, `IdentityMappingRepository.findGrantsByUserId`). | ADR-013 requires the end-user token to contain both Identity and resource-service audiences, Identity failure to deny, and resource services to make their own resource decisions. |
| Permission lifecycle | `docs/database/AUTHORIZATION-DATA-DICTIONARY.md`; migrations V4, V10, and V11-V13. | V11 activates `account:create`, `account:manage`, and `transfer:read`; V12 activates `party:read` and `party:update`; V13 registers the restricted `transfer:approval:refresh` permission. V11/V12 abort if matching legacy grants or active assignments would become effective. No Role Version is published and no Role Assignment is seeded. |
| Scope model | ADR-014 §6 says only `SELF`, `ORGANIZATION`, and `BRANCH`; V10 and the data dictionary also support `ACCOUNT`. | ADR and implementation docs are inconsistent. The implementation uses existing scopes and will align ADR-014 to the already-migrated `ACCOUNT` scope; it will not add `PARTY`, `TRANSFER`, or `GLOBAL`. |
| Identity token forwarding | Account sends the end-user bearer token to Identity. Its `IdentityClientProperties` URI-validation block was commented out (`services/account-service/src/main/java/com/banking/platform/account/config/IdentityClientProperties.java`). | Restored HTTPS validation; local HTTP is permitted only for explicit loopback development configuration. Branch and Transfer now use bounded Identity clients with the same fail-closed URL policy. |

## 3. Root causes and impact

- **Split authorization sources:** resource services sometimes trust signed JWT permission claims while the accepted architecture makes Identity grants authoritative for migrated paths. Different token claims and Identity state can disagree.
- **Unfinished permission lifecycle:** permissions and Role Versions are deliberately pending/draft until resource-level checks and provisioning are ready. A code-only switch to Identity would deny legitimate callers; activating broad permissions first could authorize more than intended.
- **Scope/resource mismatch:** Branch creation has no target branch yet; Account creation identifies a Party but not its branch; Transfer records have organization and maker but no Party/Branch scope; existing transfer claims use `TRANSFER`, which Identity does not support.
- **Unverified Identity provisioning:** the catalog has no default assignments. Provisioning is controlled and audited; direct SQL or ad-hoc production writes are not part of this plan.
- **Potential bearer forwarding risk:** Account's Identity base-URL validation is commented out. This is a configuration-sensitive risk to fix before adding more callers to that integration pattern.

## 4. Target design and implementation principles

1. Keep authentication in each resource service; forward the authenticated end-user bearer token to Identity `/v1/identity/me`. The token must validate for both `identity-service` and the resource service.
2. Use only Identity's effective grants for migrated user permissions. Never fall back to JWT `*_permissions` or `*_grants` when Identity is unavailable or returns no grant.
3. Keep object-level checks inside Account, Branch, and Transfer. An Identity grant is permission/scope evidence, not proof that the referenced resource belongs to that scope.
4. Reuse Account's bounded Identity lookup pattern for new callers, with explicit timeout, error mapping, and fail-closed tests. Do not copy unsafe URL configuration.
5. Preserve API routes and DTOs unless an approved scope decision cannot be enforced with existing resource data. Do not add a `GLOBAL` scope implicitly.
6. Activate only permission codes whose owner-service checks and tests are deployed; guard activation against existing legacy grants and active assignments. Keep unsupported Role Versions in DRAFT and seed no assignments.
7. Leave the existing Retail Transfer Identity authorization unchanged except for tests directly needed to prevent regressions.

## 5. Decisions selected under delegated authority

| Decision | Selected policy | Rationale / remaining boundary |
|---|---|---|
| Account create scope | `account:create SELF`, with the requested partyId equal to the mapped Identity Party. | Avoids trusting an absent branch field or inventing Party-to-Branch linkage. Bank staff creating accounts for customers is deferred. |
| Party read/update scope | `party:read SELF` / `party:update SELF`; the Identity principal Party ID and exact grant scope ID must both match the target Party. | Makes revocation effective on the next request, without introducing the unsupported `PARTY` scope or staff-wide access. |
| Account manage scope | `account:manage ACCOUNT` matching the exact account UUID; no user-self block/unblock or branch-wide fallback. | Uses the existing supported `ACCOUNT` scope and limits disruptive state changes to explicitly assigned accounts. |
| Branch read/list | `branch:read BRANCH`; only exact assigned Branch IDs are visible. | No global/read-all permission is inferred. |
| Branch creation | `branch-catalog-admin` Keycloak client role scoped to the Branch Service client, separately provisioned by a realm administrator. | Branch creation has no target resource to scope; keep it outside user Identity grants and record provisioning as NOT VERIFIED. |
| Corporate Transfer read | Maker ownership remains allowed after active Identity resolution; other reads require `transfer:read ORGANIZATION` matching `organizationId`. | Uses supported organization scope and removes global/TRANSFER claim bypass. |
| Retail Transfer access | Internal GET and reconcile require the submitting user; no global transfer-read claim. | The Retail record has no organization scope. Operations reconciliation remains a separate controlled workflow. |
| Transfer execution | Require `transfer:execute ORGANIZATION`; keep the permission RESTRICTED and deny until a separately approved execution workflow exists. | The route currently changes execution state without caller authorization; financial execution must remain fail-closed. |
| Transfer refresh | Require `transfer:approval:refresh ORGANIZATION` and `payment:reconcile ORGANIZATION`; both remain RESTRICTED and are not issued by the generic Identity resolver. | Prevents a read-only role or maker self-read from triggering persisted status/audit mutations. Refresh is unavailable until a separate controlled workflow is implemented. |
| Permission lifecycle | Activate account:create, account:manage, transfer:read, party:read, and party:update only after code/tests; register approval refresh as RESTRICTED. Keep current Role Versions in DRAFT and seed no assignments. V11/V12 abort if matching legacy grants or active assignments exist. | Prevents stale authorization rows becoming effective. User access remains dependent on separate audited provisioning and is NOT VERIFIED. |
| Scope vocabulary | Align ADR-014 to V10's existing `ACCOUNT` support; use `SELF` for mapped-Party access and do not add `PARTY`, `TRANSFER`, or `GLOBAL`. | Avoids a new database scope migration and keeps every implemented check expressible with existing resource metadata. |
| Runtime rollout | Keep Keycloak audience/role/client provisioning separate from source code; verify in staging before production. | Local tests cannot prove deployed audiences, roles, or operator assignments. |

## 6. Proposed execution phases

| Phase | Work | Gate / dependency |
|---|---|---|
| 0 — Policy and contract | Record the selected §5 policy; align ADR-014 and the authorization data dictionary; add no new scope types. | Policy is selected under user's delegated decision; deployment provisioning remains separate. |
| 1 — Harden Identity lookups | Restore Account Identity URL validation and add a focused test; add bounded fail-closed Identity clients for Party and Branch; normalize Transfer Identity error handling. | No secrets in source; dual audiences are verified only in staging. |
| 2 — Account authorization | Enforce account:create SELF and account:manage ACCOUNT; preserve seed client-role path. | Account tests cover correct/wrong Party, missing permission, account mismatch, and Identity failure. |
| 3 — Branch authorization | Enforce branch:read BRANCH for get/list; require branch-catalog-admin role for create. | Branch tests cover enumerated list, cross-Branch denial, missing role, and Identity outage. |
| 4 — Transfer authorization | Enforce Identity-backed maker/org reads, dedicated restricted approval/payment refresh, maker-only retail internal access, and restricted transfer execution. | Tests prove `transfer:read` cannot trigger refresh and cover exact dedicated organization scopes. |
| 5 — Permission lifecycle | Add guarded additive migrations to activate enforced permission codes and register refresh permission as RESTRICTED; publish no Role Version and seed no assignment. | Guards fail on matching legacy grants/active assignments; Identity integration tests verify statuses and no seeded assignments. |
| 6 — Cutover and verification | In staging, provision least-privilege users, exercise allow/deny cases, verify Identity and resource audiences, then deploy code and assignments in order. | Production client/assignment behavior remains NOT VERIFIED until runtime evidence is collected. |

## 7. Expected files and contract impact

Expected code/test changes after decisions:

- Account: `AccountAuthorizationService`, `IdentityClientProperties`, `AccountController`, and authorization/configuration tests.
- Branch: bounded Identity principal client/configuration, `BranchAuthorizationService`, Branch error mapping, and authorization/integration tests.
- Transfer: hardened Identity principal client/configuration, `ChannelAuthorizationService`, read/refresh/execute route checks, HTTPS Ledger URL validation, and authorization/integration tests.
- Identity: additive guarded V11/V12/V13 permission lifecycle migrations plus integration coverage; no scope schema change, Role Version publication, or user assignment.
- Docs: ADR-014, authorization data dictionary, security architecture, this plan, and final report. API routes and DTOs remain unchanged.

**Database migration:** V11/V12 update Permission Catalog lifecycle states only after verifying no matching legacy grants or active Role Assignments exist; V13 registers an additional restricted refresh permission. They add no tables or scope values and do not create assignments.

**API compatibility:** authorization-only changes preserve current routes and payloads. Adding branch context to account creation or exposing branch ownership metadata would change an internal/public contract and requires separate approval plus compatibility tests; prefer deriving authoritative resource data server-side if feasible.

## 8. Required regression tests

- Missing token → 401; authenticated caller with no active Identity mapping → deny; expired/revoked/disabled grants → deny.
- Missing permission, wrong scope type, wrong scope ID, and wrong owner/branch/organization → deny without returning protected data or mutating state.
- Correct Identity grant and matching resource ownership/scope → allow for each migrated operation.
- Identity 403 maps to authorization denial; Identity timeout, 5xx, malformed/empty principal, or wrong audience fails closed and never invokes the business mutation.
- Account create must verify the requested Party equals the Identity-mapped Party and that an exact `account:create SELF` grant exists; no client-supplied scope is trusted without Identity validation.
- Branch list returns only explicitly granted Branches; get hides out-of-scope Branch existence per existing not-found behavior.
- Transfer read covers maker access and each approved reader scope; unrelated callers do not receive transfer details.
- Existing Account SELF read, Retail Transfer SELF/ACCOUNT/BRANCH authorization, Party scope, and Ledger service-authentication regressions remain green.
- Test Identity grant expiry/revocation and overlapping assignments using Identity integration tests; do not rely only on mocked JWT claims.

## 9. Rollback and safety

- Do not roll back to an authorization path that re-enables broad JWT claims as a routine availability fix. A code rollback that restores legacy claims reopens the prior bypass and requires explicit incident approval, time limit, compensating network controls, and a tracked roll-forward.
- If permissions or token audiences are missing, fail closed and restore service through corrected provisioning/role publication rather than enabling a success-shaped fallback.
- Role/permission status and assignment rollback must use the approved audited provisioning workflow. Do not directly edit production grants or mutate published Role Versions.
- If deployment denies legitimate callers, pause cutover and roll forward a corrected policy/assignment after review; preserve existing data and do not run destructive migrations.

## 10. Acceptance criteria

1. Every migrated operation has one documented Identity permission and approved scope policy; no ambiguous global or implicit scope remains.
2. Identity grants are authoritative for migrated user actions. No JWT permission fallback succeeds for those actions.
3. Resource owners verify the grant scope against authoritative resource data; request-body IDs alone are not authorization.
4. Permission codes are ACTIVE only after service enforcement and tests are deployed; assignments are created only through approved, audited, least-privilege Role Versions.
5. Identity/token/configuration failures fail closed with bounded timeouts and no business mutation.
6. Regression tests cover deny and allow cases for every operation and preserve existing banking behavior.
7. All affected modules compile and targeted integration/security tests pass before cutover.
8. Keycloak dual audiences, Role/Permission assignments, Identity endpoint availability, and deployment network behavior are runtime-verified or explicitly marked NOT VERIFIED.
9. No API contract changes. The only database change is additive and guarded; it does not alter business records, assignments, Role Versions, or existing grants.

## 11. Implementation status / NOT VERIFIED

- Implemented Account create with `account:create SELF` bound to the requested Party and Account block/unblock with exact `account:manage ACCOUNT`; the retail-seed client-role path remains unchanged.
- Restored HTTPS/loopback-only Identity URL validation for Account; added bounded fail-closed Identity lookups for Branch and Transfer.
- Branch get/list now use exact `branch:read BRANCH` grants. Branch creation requires `branch-catalog-admin` under `resource_access.branch-service.roles`.
- Party GET/PATCH resolve current Identity state; access requires a matching mapped Party and exact `SELF` grant. Stale JWT grants no longer authorize profile access; Identity outage fails closed.
- Corporate Transfer reads require maker ownership or `transfer:read ORGANIZATION`; approval/payment refresh require distinct restricted organization-scoped grants. Retail internal read/reconcile is submitter-only.
- Transfer execution requires `transfer:execute ORGANIZATION`, which remains RESTRICTED and is not emitted by generic Identity resolution; no state change proceeds without that grant.
- Identity V11/V12 activate only the covered Account/Transfer/Party permissions if matching legacy grant rows and active assignments are absent; V13 registers approval refresh as RESTRICTED. They publish no Role Versions and create no user assignments.
- Transfer Ledger base URL requires HTTPS unless explicit local HTTP is enabled; production endpoint/TLS remain NOT VERIFIED.
- All six security-related modules pass the final targeted suite; local Kubernetes rendering succeeds. Keycloak and deployment runtime remain NOT VERIFIED.
- Runtime Identity/Keycloak provisioning, dual-audience tokens, `branch-catalog-admin`, Identity TLS endpoints, user assignments, and staging/production behavior remain NOT VERIFIED.
- Teller-created-for-customer accounts and operational retail-transfer reconciliation are intentionally deferred; no broad scopes or JWT claim fallbacks are introduced.
