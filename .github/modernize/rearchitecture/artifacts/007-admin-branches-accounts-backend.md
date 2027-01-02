# 007 — Admin Branches and Accounts (Backend)

## Result

Implemented Admin-only branch catalog access and exact-account staff read/state
operations. The caller must carry the Admin-channel `core-banking-admin:staff`
role and resolve to an active Identity principal. Resource grants are checked
against exact `BRANCH` or `ACCOUNT` UUIDs; no global or cross-scope expansion is
introduced.

- Branch reads require `branch:read` / `BRANCH` for each returned/queried
  branch. Branch creation also requires `branch-service:branch-catalog-admin`.
- New `GET /v1/admin/accounts/{accountId}` requires
  `account:read` / `ACCOUNT`; its response masks the account number and omits
  the owner Party ID.
- Admin block/unblock routes require `account:manage` / `ACCOUNT`, exact
  account UUID, required reason, and correlation ID. Audit actor comes from
  Identity `userId`, not a caller header. Existing account block/unblock paths
  now enforce the same Admin role and exact scope.
- No branch update/deactivation/delete contract was added.

## Maker-checker and audit policy

Existing project decisions do not define a maker-checker requirement for
account block/unblock. Corporate maker-checker authority is Corporate-owned and
was not reused. The account transition already writes a status-history audit
record; this implementation requires the reason/correlation and uses the
canonical Identity actor. If a separate owner policy requires dual control,
the direct transition must remain unavailable until a durable approval workflow
is approved.

## Changed files

- `services/branch-service/src/main/java/com/banking/platform/branch/application/BranchAuthorizationService.java`
- `services/branch-service/src/main/java/com/banking/platform/branch/application/BranchService.java`
- `services/branch-service/src/test/java/com/banking/platform/branch/application/BranchAuthorizationServiceTests.java`
- `services/branch-service/src/test/java/com/banking/platform/branch/web/BranchEndpointIntegrationTests.java`
- `services/account-service/src/main/java/com/banking/platform/account/application/AccountAuthorizationService.java`
- `services/account-service/src/main/java/com/banking/platform/account/application/AccountService.java`
- `services/account-service/src/main/java/com/banking/platform/account/web/AccountController.java`
- `services/account-service/src/main/java/com/banking/platform/account/web/AdminAccountController.java`
- `services/account-service/src/test/java/com/banking/platform/account/application/AccountAuthorizationServiceTests.java`
- `services/account-service/src/test/java/com/banking/platform/account/application/AccountServiceTests.java`
- `services/account-service/src/test/java/com/banking/platform/account/web/AccountEndpointIntegrationTests.java`
- UNVERIFIED historical reference: `docs/specs/admin-branches-accounts/api-contract.md` (no matching document was found in the repository).

## Upstream Artifacts Consumed

- UNVERIFIED historical references: `docs/plans/three-frontends/tasks/T016-admin-branches.md`,
  `docs/plans/three-frontends/tasks/T017-admin-accounts.md`, and
  `docs/specs/admin-users-roles/api-contract.md` (no matching documents were found).
- `docs/decisions/ADR-014-role-permission-and-identity-grant-framework.md` — active
  Identity grant model, supported scopes, and Corporate approval boundary.
- `docs/security/AUTHORIZATION-DATA-DICTIONARY.md` — active `account:read`,
  `account:manage`, and `branch:read` permission semantics.
- `docs/specifications/features/channels-operations.md` — explicit Admin
  permission and durable audit requirements.

## Evidence Mapping

- UNVERIFIED historical reference: `T016-admin-branches.md#Acceptance` → branch list/detail require Admin role
  and explicit branch scopes; create requires both channel and catalog roles.
- `T017-admin-accounts.md#Acceptance` → exact account lookup and operations
  are separated from customer `SELF` APIs; tested mismatched account scope
  returns `403`.
- `ADR-014#Decisions 6–8` → only supported exact resource scopes are used;
  no global scope or JWT permission fallback was added.
- `AUTHORIZATION-DATA-DICTIONARY.md#Permission status inventory` → staff
  lookup uses active `account:read ACCOUNT`; state mutation uses active
  `account:manage ACCOUNT`.
- `phase-7-channels-operations/feature-spec.md#REQ-004, REQ-006` → Admin
  channel/resource authorization and actor/action/resource/correlation/time
  audit evidence are enforced/tested.

## Test Results

- Command: `./mvnw -f services/branch-service/pom.xml test`
  - Passed: 15
  - Failed: 0
  - Skipped: 0
  - Runtime endpoint coverage: branch create, scoped list/detail, authorization
    denials, and database audit.
- Command: `./mvnw -f services/account-service/pom.xml test`
  - Passed: 46
  - Failed: 0
  - Skipped: 0
  - Runtime endpoint coverage: exact staff lookup, block, unblock, denial for
    mismatched scope, masked response, and persisted actor/reason/correlation.
- `git diff --check` on task-changed tracked files: passed.

## Remaining rollout considerations

- The local realm source defines `core-banking-admin:staff`; provisioning the
  `branch-service:branch-catalog-admin` client role and branch-scoped Identity
  grants must be verified in the target Keycloak/Identity environment.
- No account block/unblock maker-checker policy was found in the consumed
  project decisions; see the policy boundary above before enabling any new
  dual-control requirement.
