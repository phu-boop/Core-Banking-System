# User-Provisioning Readiness Investigation Report

**Branch**: `modernize/java-20261222124829`  
**Date**: 2026-12-24 (HEAD: `2b1ccbe`)  
**Investigator**: Planning agent (read-only)

---

## Summary

**The backend is complete and the frontend is already integrated.** Both were implemented in prior commits (`0b89f2a`, `e3c11f8`) that are ahead of `origin`. Three additional commits (`ca23049`, `7562a13`, `c3a823f`, `2b1ccbe`) added security hardening and Sonner toast support for internet-banking. The outstanding gaps are:

1. **Sonner not installed in teller-portal and admin-portal** — only `internet-banking` has it. The user asked to add Sonner error toasting to the user-provisioning frontend, but those two apps still have no Sonner dependency and no toast calls in their provisioning components.
2. **P0-4 open**: HTTP calls to Party/Keycloak inside `@Transactional`, `markPartialNewTransaction` with `REQUIRES_NEW` lock risk, and no concurrency tests are still unresolved per the spec.
3. **Operational prerequisites** (Keycloak service clients, secrets, branch/party Keycloak clients) must be provisioned outside the repo before the backend can run end-to-end.

---

## Backend Completeness

### 1. `UserProvisioningController` at `/internal/v1/user-provisioning/**`

**Exists.** File:
```
services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/web/UserProvisioningController.java
```
Endpoints implemented:
- `POST /internal/v1/user-provisioning/requests` — create request (teller)
- `GET  /internal/v1/user-provisioning/requests/{requestId}` — get by ID
- `GET  /internal/v1/user-provisioning/requests?branchId=&status=&page=&size=` — paginated list
- `POST /internal/v1/user-provisioning/requests/{requestId}/decisions` — approve/reject
- `POST /internal/v1/user-provisioning/requests/{requestId}/apply` — `@PreAuthorize("hasAuthority('operator')")`
- `POST /internal/v1/user-provisioning/requests/{requestId}/activate` — `@PreAuthorize("hasAuthority('operator')")`

All Java files currently under `services/identity-provisioner/src/main/java/`:

| File | Class | Purpose |
|---|---|---|
| `web/UserProvisioningController.java` | `UserProvisioningController` | REST controller for all user-provisioning endpoints |
| `web/ProvisioningController.java` | `ProvisioningController` | Existing role-assignment/revocation endpoints (unchanged) |
| `web/RetailSeedController.java` | `RetailSeedController` | Local seed — unchanged |
| `web/ProvisioningExceptionHandler.java` | `ProvisioningExceptionHandler` | Maps `ProvisioningException` to RFC 9457 responses |
| `application/UserProvisioningService.java` | `UserProvisioningService` | Business logic: createRequest/decide/apply/activate |
| `application/UserProvisioningAuthorizationService.java` | `UserProvisioningAuthorizationService` | Resolves Identity grants from DB (no JWT claim trust) |
| `application/ProvisioningService.java` | `ProvisioningService` | Existing ASSIGN_ROLE/REVOKE_ASSIGNMENT — unchanged |
| `application/RetailSeedService.java` | `RetailSeedService` | Local seed — unchanged |
| `application/RetailSeedAuditService.java` | `RetailSeedAuditService` | Local seed audit |
| `application/RetailSeedStateConflictException.java` | — | Local seed |
| `application/ProvisioningException.java` | `ProvisioningException` | Shared exception type |
| `application/port/out/UserProvisioningRepository.java` | `UserProvisioningRepository` | Repository port for user-provisioning workflow |
| `application/port/out/UserProvisioningKeycloakClient.java` | `UserProvisioningKeycloakClient` | Port for Keycloak admin calls |
| `application/port/out/UserProvisioningPartyClient.java` | `UserProvisioningPartyClient` | Port for Party service calls |
| `application/port/out/UserProvisioningBranchClient.java` | `UserProvisioningBranchClient` | Port for Branch service validation |
| `application/port/out/ProvisioningRepository.java` | `ProvisioningRepository` | Existing role-assignment repo port |
| `application/port/out/KeycloakAdminClient.java` | `KeycloakAdminClient` | Port for existing Keycloak admin client (Retail Seed) |
| `application/port/out/PartySeedClient.java` | `PartySeedClient` | Port for Retail Seed party client |
| `application/port/out/AccountSeedClient.java` | `AccountSeedClient` | Port for Retail Seed account client |
| `application/port/out/RetailSeedStore.java` | `RetailSeedStore` | Retail Seed persistence port |
| `config/UserProvisioningClientConfiguration.java` | `UserProvisioningClientConfiguration` | OAuth2 client beans for Keycloak/Party/Branch (qualified, conditional) |
| `config/UserProvisioningProperties.java` | `UserProvisioningProperties` | Config record for `provisioner.user-provisioning.*` |
| `config/ProvisionerSecurityConfiguration.java` | `ProvisionerSecurityConfiguration` | JWT resource server + authority converter |
| `config/ProvisionerSecurityProperties.java` | `ProvisionerSecurityProperties` | Security config properties |
| `config/ProvisionerRetailSeedProperties.java` | `ProvisionerRetailSeedProperties` | Retail Seed properties |
| `config/RetailSeedClientConfiguration.java` | `RetailSeedClientConfiguration` | OAuth2 client beans for Retail Seed (separate from user-provisioning) |
| `integration/OidcUserProvisioningKeycloakClient.java` | `OidcUserProvisioningKeycloakClient` | Real Keycloak admin client (`@ConditionalOnProperty keycloak-admin-enabled=true`) |
| `integration/OidcUserProvisioningPartyClient.java` | `OidcUserProvisioningPartyClient` | Real Party service client (`@ConditionalOnProperty party-client-enabled=true`) |
| `integration/OidcUserProvisioningBranchClient.java` | `OidcUserProvisioningBranchClient` | Real Branch service client (`@ConditionalOnProperty branch-validation-enabled=true`) |
| `integration/StubUserProvisioningKeycloakClient.java` | `StubUserProvisioningKeycloakClient` | Fail-closed stub (active when keycloak-admin-enabled=false) |
| `integration/StubUserProvisioningPartyClient.java` | `StubUserProvisioningPartyClient` | Fail-closed stub (active when party-client-enabled=false) |
| `integration/StubUserProvisioningBranchClient.java` | `StubUserProvisioningBranchClient` | Fail-closed stub (active when branch-validation-enabled=false) |
| `integration/OidcKeycloakAdminClient.java` | `OidcKeycloakAdminClient` | Retail Seed Keycloak client (unchanged) |
| `integration/OidcPartySeedClient.java` | `OidcPartySeedClient` | Retail Seed Party client |
| `integration/OidcAccountSeedClient.java` | `OidcAccountSeedClient` | Retail Seed Account client |
| `integration/SeedIntegrationException.java` | — | Retail Seed exception |
| `persistence/JdbcUserProvisioningRepository.java` | `JdbcUserProvisioningRepository` | JDBC impl of `UserProvisioningRepository` |
| `persistence/JdbcProvisioningRepository.java` | `JdbcProvisioningRepository` | Existing role-assignment JDBC repo |
| `persistence/JdbcRetailSeedStore.java` | `JdbcRetailSeedStore` | Retail Seed persistence |
| `domain/UserProvisioningRequest.java` | `UserProvisioningRequest` | Domain record |
| `domain/UserProvisioningResponse.java` | `UserProvisioningResponse` | API response DTO |
| `domain/UserProvisioningListResponse.java` | `UserProvisioningListResponse` | Paginated list DTO |
| `domain/CreateUserProvisioningRequest.java` | `CreateUserProvisioningRequest` | Input record for POST /requests |
| `domain/UserProvisioningDecisionRequest.java` | `UserProvisioningDecisionRequest` | Input for POST /decisions |
| `domain/UserProvisioningApplyRequest.java` | `UserProvisioningApplyRequest` | Input for POST /apply |
| `domain/UserProvisioningActivateRequest.java` | `UserProvisioningActivateRequest` | Input for POST /activate |
| `domain/ProvisioningCommand.java` | `ProvisioningCommand` | Existing role-assignment domain |
| `domain/ProvisioningPreview.java` | `ProvisioningPreview` | Existing |
| `domain/ProvisioningResponse.java` | `ProvisioningResponse` | Existing |
| `domain/RetailSeedPrepareRequest.java` | — | Retail Seed |
| `domain/RetailSeedResponse.java` | — | Retail Seed |
| `IdentityProvisionerApplication.java` | — | Spring Boot entry point |

### 2. DB Migrations

Migrations are in `services/identity-service/src/main/resources/db/migration/` (identity-provisioner has no migration directory — it shares the identity-service DB via `identity_schema`).

**Latest version: V16.**

| File | Content |
|---|---|
| `V14__create_user_provisioning_workflow.sql` | **EXISTS.** Creates `user_provisioning_request`, `user_provisioning_idempotency_record`, `user_provisioning_step`, `user_provisioning_audit` tables with constraints, indexes, and append-only audit trigger. Grants to `identity_service_provisioner`. |
| `V15__seed_user_provisioning_permissions.sql` | **EXISTS.** Inserts `user-provisioning:request`, `user-provisioning:approve`, `user-provisioning:read` into `permission_catalog` ACTIVE. Creates `BANK_TELLER` v1 (PUBLISHED) and `BRANCH_MANAGER` v1 (PUBLISHED) role versions with correct permissions. |
| `V16__grant_provisioner_authorization_grant_read.sql` | **EXISTS.** `GRANT SELECT ON identity_schema.authorization_grant TO identity_service_provisioner` — required for `UserProvisioningAuthorizationService` to resolve branch grants. |

### 3. `UserProvisioningService` — full summary

**Exists.** Full content read.

Methods implemented:
- `createRequest(body, jwt, idempotencyKey, correlationId)` — validates, checks idempotency, calls `requireRequestGrant`, validates branch (via `branchClient`), checks username/email/customerRef conflicts, validates Party if `LINK_EXISTING_PARTY`, inserts request + audit + idempotency record. No Keycloak/Party creation at this step.
- `getRequest(requestId, jwt)` — finds request, enforces read grant or operator/approver role.
- `listRequests(branchId, status, page, size, jwt)` — enforces read grant, paginates.
- `decide(requestId, body, jwt, idempotencyKey, correlationId)` — locks row, checks PENDING_APPROVAL, enforces maker-checker (`approver != initiator`), records APPROVED or REJECTED, audit.
- `apply(requestId, body, jwt, idempotencyKey, correlationId)` — SOD check (operator != requester, operator != approver), runs saga steps: `executePartySaga` → `executeKeycloakSaga` → `executeIdentityMappingSaga` → `executeRoleAssignmentSaga` (optional), records READY_TO_ACTIVATE.
- `activate(requestId, body, jwt, idempotencyKey, correlationId)` — SOD check, verifies Keycloak user disabled + `UPDATE_PASSWORD`, enables user, records COMPLETED.

Known gap (P0-4): HTTP calls to Party/Keycloak happen inside the `@Transactional` boundary of `apply`. The spec acknowledges this in P0-4 as still open.

### 4. `JdbcUserProvisioningRepository`

**Exists** at:
```
services/identity-provisioner/src/main/java/com/banking/platform/identityprovisioner/persistence/JdbcUserProvisioningRepository.java
```

### 5. New permissions in migration SQL

**All three exist in V15:**
```sql
INSERT INTO identity_schema.permission_catalog (permission_code, status, description)
VALUES
    ('user-provisioning:request', 'ACTIVE', ...),
    ('user-provisioning:approve', 'ACTIVE', ...),
    ('user-provisioning:read',    'ACTIVE', ...)
ON CONFLICT (permission_code) DO NOTHING;
```

### 6. Oidc client classes

All three **exist and are fully implemented**:

**`OidcUserProvisioningKeycloakClient`** (`@ConditionalOnProperty keycloak-admin-enabled=true`):
- `createDisabledUser()` — POST to `/admin/realms/{realm}/users`, sets `enabled=false`, required action `UPDATE_PASSWORD`, attributes `partyId`+`provisioningRequestId`. Fetches created user UUID via exact username lookup.
- `inspectUser()` — GET user, returns `KeycloakUserInfo` with enabled/passwordUpdateRequired/partyId/provisioningRequestId.
- `enableUser()` — verifies `UPDATE_PASSWORD` retained, then PUT `enabled=true`. Idempotent if already enabled.
- Uses `@Qualifier("userProvisioningKeycloakAuthorizedClientManager")` — no collision with Retail Seed beans.

**`OidcUserProvisioningPartyClient`** (`@ConditionalOnProperty party-client-enabled=true`):
- `createParty()` — POST `/v1/customers` with `partyType=INDIVIDUAL`, `displayName`, `managingBranchId`, `individualProfile`; `Idempotency-Key: requestId`.
- `validateParty()` — GET `/internal/v1/parties/{partyId}/reference`; asserts `INDIVIDUAL` + `ACTIVE`.
- 503 on network failure; 422 on bad data.

**`OidcUserProvisioningBranchClient`** (`@ConditionalOnProperty branch-validation-enabled=true`):
- `validateBranch()` — GET `/internal/v1/branches/{branchId}/reference`; asserts `ACTIVE`. 422 on not-found/inactive; 503 on network failure.

Fail-closed stubs exist for all three and are active when the respective `*-enabled=false` (the default).

### 7. `UserProvisioningClientConfiguration`

**Exists.** Creates three separate `OAuth2AuthorizedClientManager` + `RestClient` pairs (`@Qualifier`), each `@ConditionalOnProperty`, for Keycloak-admin, Party, and Branch integrations. No bean collision with `RetailSeedClientConfiguration`.

### 8. `UserProvisioningService.java` — current content

Full file read; summarized in item 3 above. The file is 614+ lines.

### 9. Build status

The latest commit (`2b1ccbe`) message states:
> `Verification: ./mvnw -B -ntp verify — all 17 reactor modules passed`

Build was not re-run here (read-only investigation). The commit explicitly verifies all 17 modules pass.

### 10. Git log — user-provisioning commits

```
2b1ccbe  fix(identity): dedicated IDENTITY_NOT_PROVISIONED code, AccessDeniedException handlers, integration tests
c3a823f  feat(frontend): Sonner toast integration for RFC 9457 error responses
7562a13  feat(p4): security hardening, JwtDecoder for reporting, error contract ADR
ca23049  feat(p3): transaction boundaries, UNKNOWN state, ledger invariants, DLT metrics
e3c11f8  feat(user-provisioning): implement frontend UI for admin and teller portals  ← ahead of origin
0b89f2a  feat(user-provisioning): implement staff-assisted user provisioning workflow  ← origin HEAD
```

The backend (`0b89f2a`) and frontend (`e3c11f8`) are both implemented locally. The origin is at `e3c11f8`.

---

## Frontend Readiness Check

### 11. `frontend/apps/teller-portal/src/` — pages and API routes

**Pages:**
- `app/page.tsx` — dashboard/home
- `app/login/page.tsx` — login
- `app/forbidden/page.tsx` — 403
- `app/unauthorized/page.tsx` — 401
- `app/[...feature]/page.tsx` — catch-all feature page
- `app/user-provisioning/page.tsx` — request list for teller branch
- `app/user-provisioning/[requestId]/page.tsx` — request detail

**BFF API routes:**
- `app/api/auth/[...nextauth]/route.ts` — NextAuth Keycloak handler
- `app/api/user-provisioning/requests/route.ts` — `GET` list + `POST` create
- `app/api/user-provisioning/requests/[requestId]/route.ts` — `GET` detail

**Components:**
- `components/user-provisioning-workspace.tsx` — full create form + list panel
- `components/provisioning-request-detail.tsx` — detail view
- `components/provisioning-error-notice.tsx` — error display component

**Libs:**
- `lib/provisioning-api.ts` — `callIdentityProvisioner`, `configuredBranchId`, response helpers
- `lib/server-session.ts` — `getServerAccessToken`, `isSameOriginMutation`
- `lib/navigation.mjs` / `.d.mts` — route utilities
- `lib/capabilities.mjs` / `.d.mts` — capability flags

### 12. `frontend/apps/admin-portal/src/` — pages and API routes

**Pages:**
- `app/page.tsx` — dashboard
- `app/login/page.tsx`, `app/forbidden/page.tsx`, `app/unauthorized/page.tsx`
- `app/[feature]/page.tsx` — catch-all
- `app/user-provisioning/page.tsx` — request list for branch
- `app/user-provisioning/[requestId]/page.tsx` — request detail
- `app/user-provisioning/operations/page.tsx` — apply/activate workspace for IAM operator

**BFF API routes:**
- `app/api/auth/[...nextauth]/route.ts` — NextAuth Keycloak handler
- `app/api/user-provisioning/requests/route.ts` — `GET` list
- `app/api/user-provisioning/requests/[requestId]/route.ts` — `GET` detail
- `app/api/user-provisioning/requests/[requestId]/decisions/route.ts` — `POST` approve/reject
- `app/api/user-provisioning/requests/[requestId]/apply/route.ts` — `POST` apply
- `app/api/user-provisioning/requests/[requestId]/activate/route.ts` — `POST` activate

**Components:**
- `components/admin-request-detail.tsx` — full detail + APPROVE/REJECT/APPLY/ACTIVATE actions
- `components/operations-workspace.tsx` — operator workspace (apply/activate)
- `components/provisioning-error-notice.tsx` — error display
- `components/provisioning-request-list-panel.tsx` — paginated request list

**Libs:** Same pattern as teller-portal.

### 13. `frontend/apps/teller-portal/src/app/api/user-provisioning/`

**Exists:**
- `requests/route.ts` — GET + POST
- `requests/[requestId]/route.ts` — GET

### 14. `frontend/apps/admin-portal/src/app/api/user-provisioning/`

**Exists:**
- `requests/route.ts` — GET
- `requests/[requestId]/route.ts` — GET
- `requests/[requestId]/decisions/route.ts` — POST
- `requests/[requestId]/apply/route.ts` — POST
- `requests/[requestId]/activate/route.ts` — POST

### 15. Authentication setup

Both portals use **NextAuth.js with Keycloak PKCE** (public client, `token_endpoint_auth_method: "none"`):
- **teller-portal**: `clientId = process.env.AUTH_KEYCLOAK_ID ?? "core-banking-teller"`, cookie prefix `teller.authjs.*`, JWT session 60 min.
- **admin-portal**: `clientId = process.env.AUTH_KEYCLOAK_ID ?? "core-banking-admin"`, cookie prefix `admin.authjs.*`, JWT session 60 min.

The `auth.ts` callback puts `account.access_token` into `token.accessToken`; `lib/server-session.ts` reads it server-side. The browser never receives the token directly — BFF routes pass it to the backend.

### 16. Base URL config for identity-provisioner

Both portals use identical env vars in `.env.example`:
```
IDENTITY_PROVISIONER_API_BASE_URL=http://localhost:8084
USER_PROVISIONING_BRANCH_ID=            # required UUID, injected by BFF
```
The `configuredBranchId()` function in `lib/provisioning-api.ts` validates that the env value is a valid UUID before using it. If either variable is missing, the BFF returns `503 configuration_missing`. The browser never receives or sends `branchId`.

### 17. Sonner installation status

| App | Sonner in `package.json` | Toast integration |
|---|---|---|
| `internet-banking` | ✅ `"sonner": "^1"` | Full: `ToasterProvider`, `api-error.ts`, toast calls in 5 components |
| `teller-portal` | ❌ Not installed | No Sonner usage anywhere in `src/` |
| `admin-portal` | ❌ Not installed | No Sonner usage anywhere in `src/` |

**This is the main gap.** The user asked to add Sonner error toasting to the user-provisioning UI, following the same pattern as `internet-banking`. Both `teller-portal` and `admin-portal` need:
1. `sonner` added to their `package.json`.
2. A `ToasterProvider` wrapper component (use-client, matches the pattern in `internet-banking/src/components/toaster.tsx`).
3. `<ToasterProvider />` mounted in `app/layout.tsx`.
4. `api-error.ts` (or import from a shared package) with `parseProblem()` / `toastForError()`.
5. Toast calls on API errors in `user-provisioning-workspace.tsx`, `admin-request-detail.tsx`, `operations-workspace.tsx`, `provisioning-request-detail.tsx`.

---

## Open Decisions from Spec Section 14

| # | Question | Evidence of answer in codebase |
|---|---|---|
| 1 | Extend `identity-provisioner` vs. new service? Use shared `identity_schema`? | **Answered.** `UserProvisioningController` and all classes are in `identity-provisioner`. Migrations in `identity-service` add tables to `identity_schema`. |
| 2 | Agree on `user-provisioning:request/approve/read` scope `BRANCH`? Role? | **Answered.** V15 creates all three permissions ACTIVE. `BANK_TELLER` v1 gets `request`+`read`; `BRANCH_MANAGER` v1 gets `approve`+`read`. Both PUBLISHED. |
| 3 | How to resolve Identity grant: call `identity-service` or extend security converter? Dual audience? | **Answered.** `UserProvisioningAuthorizationService` calls `ProvisioningRepository.findActiveOperator` (existing pattern that queries `identity_schema.user_identity` directly via JDBC, same DB) and then `UserProvisioningRepository.hasGrant` for permission check. No dual audience — the provisioner DB already has the grant data. V16 adds the needed `SELECT ON authorization_grant`. |
| 4 | Employee ↔ branch via Identity `BRANCH` grant or separate employee profile table? | **Answered.** Identity `BRANCH` grant with `scopeId = branchId`; no separate employee profile. Enforced in `requireRequestGrant`/`requireApproveGrant`. |
| 5 | Source of `kycReference`, `customerRequestReference`, `activationReference`? Need to store file/evidence? | **Partially answered.** All three are accepted as free-text strings from the caller (1-128 chars). No file/evidence storage system is built. The spec says Phase 1 is staff-assisted; the reference is an opaque string. |
| 6 | Phase 1: only INDIVIDUAL + NEW_CUSTOMER/LINK_EXISTING_PARTY? Corporate/guardian Phase 2? | **Answered.** `validateCreateRequest` enforces `party.partyType == "INDIVIDUAL"` → `422 INVALID_PARTY_TYPE`; `requestType` only accepts two values. |
| 7 | Embed `initialRoleVersionId` in provisioning request or separate `ASSIGN_ROLE`? | **Answered.** Embedded in the request. `executeRoleAssignmentSaga` creates the assignment in-process; falls back to SKIPPED if the role version is not assignable. |
| 8 | Who calls apply/activate (IAM operator via CLI/UI or automated worker)? 3-eyes required? | **Answered.** IAM operator calls via API (`@PreAuthorize("hasAuthority('operator')")`). 3-eyes SOD enforced: operator != initiator AND operator != approver. |
| 9 | Activation flow: OTP/email or branch verification? `activationReference` mandatory? | **Answered.** `activationReference` is mandatory (not null/blank, validated in `validateActivateRequest`). No OTP/email integration — Phase 1 uses an opaque reference string provided by the operator. |
| 10 | Build UI Teller/Admin in same sprint or backend only? | **Answered.** UI was built (`e3c11f8`). Both portals have full page/component/BFF route implementations. |
| 11 | PII/mask/retention policy for username/email/audit? | **Partially answered.** API responses use `sanitizeProvisioningResponse` from `@corebank/api-contracts/user-provisioning` (email masked at BFF layer). Retention policy is not configured in code. |
| 12 | Disable/lock/unlock user in Phase 1 or Phase 2? | **Answered (by omission).** No disable/lock/unlock endpoints exist. These are Phase 2. |
| 13 | Support multiple users per Party in Phase 1? | **Answered.** Schema allows it (`party_id` not unique on `user_provisioning_request`). `BR-010` says one Party can have multiple identities but each user maps to at most one Party. |
| 14 | Change V9 `INSERT ON user_identity` before deploy? How to restrict? | **Partially answered.** V14 adds `identity_service_provisioner` grants specifically for the new user-provisioning tables including `user_identity` insert via `ensureIdentityMapping`. The V9 table-wide INSERT is not revoked/restricted. This remains an open operational concern (spec risk table: HIGH). |

**Summary:** 10 of 14 questions are fully answered by the codebase. Questions 5, 11, and 14 are partially answered (operational/policy details not in code). Question 14 (siết V9) is a known open risk.

---

## Conclusions and Recommendations

### What is complete

- **Full backend workflow**: controller, service, authorization service, JDBC repository, three integration clients (Keycloak/Party/Branch) with fail-closed stubs, all domain DTOs, and config.
- **DB migrations V14–V16**: all four tables, constraints, trigger, grants, permissions, BANK_TELLER/BRANCH_MANAGER role versions.
- **Frontend BFF routes and pages**: teller-portal (create + list + detail) and admin-portal (list + detail + approve/reject + apply + activate).
- **`@corebank/api-contracts/user-provisioning`** shared library with validators, sanitizers, BFF client helpers.
- **Separation of duties** at every level: requester ≠ approver ≠ operator (3-eyes).
- **Idempotency** on all mutating operations; saga step table for apply retry.
- **Build passes**: all 17 modules confirmed by latest commit message.

### What is missing / needs action

1. **Sonner in teller-portal and admin-portal** — the most immediate work item. Install `sonner ^1`, add `ToasterProvider` to each app's layout, and add `toastForError()` calls on user-provisioning API errors following the `internet-banking` pattern (`src/components/toaster.tsx`, `src/lib/api-error.ts`). The provisioning error components (`provisioning-error-notice.tsx`) currently render inline error UI only.

2. **P0-4 (saga/transaction boundary)** — `UserProvisioningService.apply` calls `partyClient`/`keycloakClient` inside `@Transactional`. This can hold a DB connection while waiting for HTTP. The step table mitigates the worst-case scenario (partial state is retryable), but the lock risk noted in the spec is still present. This is a known open item and does not block frontend integration testing, but should be addressed before production.

3. **Operational prerequisites (outside repo)**:
   - Keycloak service clients `user-provisioning-keycloak-admin` (with `manage-users` on `realm-management`), `user-provisioning-party` (with `party:create` and `party-reference-reader`), `user-provisioning-branch` (with `branch-reference-reader`) must be created.
   - Env vars `PROVISIONER_UP_ADMIN_CLIENT_ID/SECRET`, `PROVISIONER_UP_PARTY_CLIENT_ID/SECRET`, `PROVISIONER_UP_BRANCH_CLIENT_ID/SECRET` and the three `*-enabled=true` flags must be set.
   - Keycloak clients `core-banking-teller` and `core-banking-admin` for the portals must be provisioned in the realm.
   - `USER_PROVISIONING_BRANCH_ID` must be set in each portal's `.env` to a valid branch UUID.
   - Until these are configured, all three integration clients fall back to their fail-closed stubs (503 responses).

4. **V9 `INSERT ON user_identity` table-wide grant** — this was flagged as a HIGH risk in the spec. It has not been restricted. For production, this should be replaced with a row-level function or a tighter grant to prevent accidental inserts outside the provisioning workflow.

5. **No unit/integration tests for `UserProvisioningService`** — the test file list under `identity-provisioner/src/test/` only shows `ProvisionerArchitectureTests.java` and `ProvisionerRetailSeedPropertiesTests.java`. Tests for the new service (the full test plan in spec section 10) have not been committed.
