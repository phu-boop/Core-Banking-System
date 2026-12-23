# Three Frontends: End-to-End Implementation Plan

**Updated:** 2026-12-22
**Scope:** Internet Banking, Admin Portal, and Teller Portal sidebar journeys
**Status:** Planning baseline; re-validate all backend/API classifications before implementation.

## 1. Goal and operating rules

Complete the three independent frontend applications from shared foundations through every current sidebar destination. This is a master roadmap; each task has a standalone plan under [`three-frontends/tasks/`](./three-frontends/tasks/).

The current applications and route implementations are the starting point, not proof that a capability is production-ready. Each task must verify current backend contracts, authorization, error semantics, and tests before connecting or enabling a workflow.

Non-negotiable rules:

- Backend services remain authoritative for authentication, permissions, ownership, branch/resource scope, and financial state.
- Reuse existing APIs and same-origin server-side BFF patterns. Do not invent endpoints or expose private provisioning APIs to browsers.
- Keep unsupported capabilities explicitly `BLOCKED`; document the missing backend contract and do not add fake operations, financial data, or transaction history.
- Do not equate Ledger posted balance with available balance.
- Treat timeouts and unknown outcomes as pending/unknown unless an authoritative backend result establishes the final state.
- Do not remove legacy routes or behavior until replacement and regression evidence are complete.
- Keep access/refresh tokens out of browser JavaScript and browser storage.

## 2. Current baseline

The repo currently contains three Next.js apps under `frontend/apps/`, shared UI/API/auth packages under `frontend/packages/`, and a retained legacy frontend under `frontend/src/`.

T001 has completed a static source review of the current route inventory, BFF contracts, endpoint scopes, and backend blockers. See the [source-verified baseline](./three-frontends/BASELINE-VERIFICATION.md) for controller/security/test evidence. Live Keycloak provisioning, production role mappings, deployed API reachability, and authenticated end-to-end behavior remain unverified.

### Internet Banking

| Route | Capability | Source-verified status |
|---|---|---|
| `/` | Customer dashboard | Existing customer account/notification summary; no recent history contract |
| `/accounts` | Customer account list and posted balance | Existing self-scoped Account integration; no available-balance contract |
| `/transfers/internal` | Retail internal transfer | Existing BFF and service contract; idempotency and ambiguous PROCESSING state are enforced |
| `/corporate` | Organization, corporate transfer, approval | Partial domain APIs; no current-user organization discovery; remain BLOCKED |
| `/notifications` | Notification inbox and unread summary | Existing user-scoped list/read APIs; no standalone customer detail GET |
| `/transactions` | Customer transaction history | No verified customer history list; remain BLOCKED |

### Admin Portal

| Route | Capability | Source-verified status |
|---|---|---|
| `/` | Admin overview | Shell exists; no aggregate admin dashboard API |
| `/users` | User directory and provisioning | Directory API is bound to `core-banking-web` role plus Party scope; provisioning is private |
| `/roles` | Roles and permissions | No public Admin role API; private operator/approver flow only |
| `/branches` | Branch directory and lifecycle | Scoped read/create APIs exist; Admin mapping unverified; no update/delete controller |
| `/accounts` | Staff account lookup and operations | Account APIs are customer-self or exact ACCOUNT-grant scoped; no Admin workflow |
| `/operations` | Operational monitoring | Reports API exists but no health/incident aggregation contract |
| `/audit` | Audit search/detail | Search API exists with `audit:read`; Admin mapping/redaction/pagination require verification |

### Teller Portal

| Route | Capability | Source-verified status |
|---|---|---|
| `/` | Teller overview and branch context | Identity principal exposes user/Party/grants; employee-to-branch assignment not verified |
| `/customers` | Branch-scoped customer lookup | Party lookup by known ID exists; no staff-scoped search/list |
| `/accounts` | Teller account lookup | Account APIs are customer-self/resource scoped; Teller scope absent |
| `/cash/deposit` | Cash deposit | No cash-drawer deposit API; retail account transfer is not cash |
| `/cash/withdrawal` | Cash withdrawal | No cash-drawer withdrawal/funds contract |
| `/receipts` | Receipt retrieval/reprint | No receipt controller/API verified |
| `/history` | Teller transaction history | No Teller history API; do not use Ledger internal endpoints |

## 3. Target architecture and boundaries

- **Internet Banking:** customer OIDC session, customer-owned account access, retail transfer, notification inbox, and only verified customer-authorized APIs.
- **Admin Portal:** independent staff OIDC client/session and admin-specific navigation. Administrative writes require server/backend authorization, scope, audit, and maker-checker where policy requires it.
- **Teller Portal:** independent staff OIDC client/session with backend-verified employee and branch context. Financial actions must go through an authorized teller business API, never direct browser-to-Ledger posting.
- **Shared packages:** visual primitives, design tokens, non-sensitive form/formatting helpers, runtime API contracts, and configuration. Do not share authorization decisions as a security boundary.
- **BFF/API boundary:** same-origin Next.js handlers where needed; server-side tokens only; bounded timeouts, response validation, no-store for sensitive data, explicit errors, and no broad success-shaped fallback.
- **Deployment:** independently deployable apps with channel-specific OIDC callback/logout URLs, secrets, origins, and runtime configuration. No new API Gateway solely for frontend convenience.

## 4. Authentication, authorization, and data handling

For each application, verify the existing Auth.js/Keycloak integration and environment configuration before changing it. Confirm the client type, PKCE/confidential-client decision, callback/logout URLs, issuer, audience, session cookie isolation, expiry behavior, and server-side token handling from actual realm/deployment configuration. Do not invent client credentials or claim provisioning is complete without evidence.

The backend must authorize every API request. Frontend navigation, disabled controls, hidden routes, and client-side roles are UX only. Admin and Teller require explicit staff identity and resource/branch scope before any staff data is fetched. Record permission, data minimization, audit, maker-checker, and denial behavior in the relevant task plan.

## 5. Execution phases and task breakdown

Execute in order. A task may proceed only when its prerequisite contracts are verified. Each T-ID links to its standalone plan; that plan is the work-package scope and acceptance checklist.

### Phase 1 — Shared foundations

- [x] T001 [Plan:1.1] Re-verify route inventory, current API contracts, permission model, and backend capability status (`three-frontends/tasks/T001-baseline-verification.md`).
- [ ] T002 [Plan:1.2] Verify independent Auth.js/Keycloak session configuration, remove sensitive auth logging, and confirm server-side token boundaries for all apps (`three-frontends/tasks/T002-channel-auth.md`).
- [ ] T003 [Plan:1.3] Establish/verify shared banking design tokens, component conventions, responsive layout, and accessible interactions (`three-frontends/tasks/T003-design-system.md`).
- [ ] T004 [Plan:1.4] Verify shared API contract and BFF integration boundaries without moving authorization into the frontend (`three-frontends/tasks/T004-api-boundaries.md`).
- [ ] T005 [Plan:1.5] Establish regression, component, contract, accessibility, and browser validation for the three apps (`three-frontends/tasks/T005-validation.md`).
- [ ] T006 [Plan:1.6] Verify independent build/deployment configuration, environment documentation, and legacy migration/rollback approach (`three-frontends/tasks/T006-deployment-migration.md`).

### Phase 2 — Internet Banking sidebar

- [ ] T007 [Plan:2.1] Verify and complete the customer dashboard (`three-frontends/tasks/T007-internet-dashboard.md`).
- [ ] T008 [Plan:2.2] Verify and complete account listing, account details, and balance semantics (`three-frontends/tasks/T008-internet-accounts.md`).
- [ ] T009 [Plan:2.3] Verify and complete internal transfer review, submission, idempotency, and status recovery (`three-frontends/tasks/T009-internet-transfers.md`).
- [ ] T010 [Plan:2.4] Keep Corporate blocked until organization discovery, membership/mandate, approval, and transfer execution are verified end-to-end (`three-frontends/tasks/T010-internet-corporate.md`).
- [ ] T011 [Plan:2.5] Verify notification inbox, unread summary, detail, and mark-read behavior (`three-frontends/tasks/T011-internet-notifications.md`).
- [ ] T012 [Plan:2.6] Keep transaction history blocked unless an authorized customer history API is implemented and verified (`three-frontends/tasks/T012-internet-history.md`).

### Phase 3 — Admin Portal sidebar

- [ ] T013 [Plan:3.1] Complete the Admin overview using only verified capability and operational status (`three-frontends/tasks/T013-admin-overview.md`).
- [ ] T014 [Plan:3.2] Verify scoped user directory; keep provisioning private until an approved public workflow exists (`three-frontends/tasks/T014-admin-users.md`).
- [ ] T015 [Plan:3.3] Keep role/permission management blocked until scoped APIs, maker-checker, and audit are ready (`three-frontends/tasks/T015-admin-roles.md`).
- [ ] T016 [Plan:3.4] Verify branch catalog and keep branch lifecycle writes blocked until Admin authorization/audit is ready (`three-frontends/tasks/T016-admin-branches.md`).
- [ ] T017 [Plan:3.5] Keep account operations blocked until staff scope, operation policy, and approval/audit rules are verified (`three-frontends/tasks/T017-admin-accounts.md`).
- [ ] T018 [Plan:3.6] Keep operations monitoring blocked until an authorized, data-classified operations API is available (`three-frontends/tasks/T018-admin-operations.md`).
- [ ] T019 [Plan:3.7] Verify audit search permissions, scope, redaction, retention, and audit-of-audit requirements (`three-frontends/tasks/T019-admin-audit.md`).

### Phase 4 — Teller Portal sidebar

- [ ] T020 [Plan:4.1] Complete Teller overview and display branch context only after backend verification (`three-frontends/tasks/T020-teller-overview.md`).
- [ ] T021 [Plan:4.2] Keep customer lookup blocked until staff identity, branch scope, PII minimization, and audit are ready (`three-frontends/tasks/T021-teller-customers.md`).
- [ ] T022 [Plan:4.3] Keep account lookup blocked until teller-scoped account and balance contracts are verified (`three-frontends/tasks/T022-teller-accounts.md`).
- [ ] T023 [Plan:4.4] Keep cash deposit blocked until posting, authorization, idempotency, audit, and receipt contracts pass backend tests (`three-frontends/tasks/T023-teller-deposit.md`).
- [ ] T024 [Plan:4.5] Keep cash withdrawal blocked until funds semantics, limits, cash-drawer, authorization, idempotency, and audit are verified (`three-frontends/tasks/T024-teller-withdrawal.md`).
- [ ] T025 [Plan:4.6] Keep receipt retrieval/reprint blocked until authoritative receipt, retention, privacy, and audit contracts are verified (`three-frontends/tasks/T025-teller-receipts.md`).
- [ ] T026 [Plan:4.7] Keep Teller history blocked until an authorized branch/teller-scoped history API is available (`three-frontends/tasks/T026-teller-history.md`).

### Phase 5 — Release gate

No separate implementation is allowed to bypass T005/T006. Before release, run the checks defined in those plans across all three apps, verify all navigation destinations and protected routes, confirm blocked features cannot submit operations, and capture deployment/runtime evidence. Keep the legacy frontend available until the migration gate passes.

## 6. Per-task plan contract

Each task plan under `three-frontends/tasks/` contains: objective, route/files in scope, current evidence and status to re-verify, prerequisites and backend gates, implementation sequence, acceptance criteria, tests, and explicit blocked outcome. The standalone plan must be updated with verified API/permission evidence before that task enters implementation.

## 6.1 Immediate security gate from T001

The Internet Banking Auth.js JWT callback currently logs the complete `token` and OAuth `account` objects. These may contain access and ID tokens. Do not execute real-user authentication or deploy this configuration until T002 removes the log and verifies that no credential-bearing auth logging remains. T001 documented this finding but did not change application code.

## 7. Requirement mapping

| Requirement | Description | Plan item | Evidence / task plan |
|---|---|---|---|
| REQ-001 | Establish a source-verified baseline for every sidebar route and backend capability | 1.1 | T001 and baseline inventory |
| REQ-002 | Preserve independent channel authentication and secure server-side session handling | 1.2 | T002 and each app Auth.js configuration |
| REQ-003 | Apply consistent, responsive, accessible banking UI without erasing channel differences | 1.3 | T003 and shared UI/app layouts |
| REQ-004 | Integrate APIs only through verified contracts and safe BFF boundaries | 1.4 | T004 and app API handlers |
| REQ-005 | Provide repeatable regression and runtime validation for all applications | 1.5 | T005 and app tests |
| REQ-006 | Preserve independent builds and a safe migration/rollback path | 1.6 | T006 and deployment configuration |
| REQ-007 | Deliver the Internet Banking dashboard route | 2.1 | T007 `/` |
| REQ-008 | Deliver customer account views with correct balance semantics | 2.2 | T008 `/accounts` |
| REQ-009 | Deliver safe internal transfer journey and truthful transaction states | 2.3 | T009 `/transfers/internal` |
| REQ-010 | Keep unsupported Corporate journeys blocked until complete backend support exists | 2.4 | T010 `/corporate` |
| REQ-011 | Deliver authorized customer notification inbox behavior | 2.5 | T011 `/notifications` |
| REQ-012 | Do not fabricate customer transaction history | 2.6 | T012 `/transactions` |
| REQ-013 | Deliver an Admin-specific overview without implied privileges | 3.1 | T013 `/` |
| REQ-014 | Support only approved, scoped user-directory/provisioning capabilities | 3.2 | T014 `/users` |
| REQ-015 | Keep role/permission changes blocked until governed backend support exists | 3.3 | T015 `/roles` |
| REQ-016 | Keep branch operations blocked until authorization and audit are verified | 3.4 | T016 `/branches` |
| REQ-017 | Keep Admin account operations blocked until staff scope and controls exist | 3.5 | T017 `/accounts` |
| REQ-018 | Keep operations monitoring blocked until a safe API exists | 3.6 | T018 `/operations` |
| REQ-019 | Verify audit search scope, redaction, and immutable-read behavior | 3.7 | T019 `/audit` |
| REQ-020 | Display only verified Teller identity and branch context | 4.1 | T020 `/` |
| REQ-021 | Keep customer lookup blocked until scoped staff access exists | 4.2 | T021 `/customers` |
| REQ-022 | Keep Teller account lookup blocked until its authorization contract exists | 4.3 | T022 `/accounts` |
| REQ-023 | Keep cash deposit blocked until the complete posting contract is verified | 4.4 | T023 `/cash/deposit` |
| REQ-024 | Keep cash withdrawal blocked until its complete funds/authorization contract is verified | 4.5 | T024 `/cash/withdrawal` |
| REQ-025 | Keep receipts blocked until authoritative receipt behavior is verified | 4.6 | T025 `/receipts` |
| REQ-026 | Keep Teller history blocked until an authorized history API exists | 4.7 | T026 `/history` |

## 8. Acceptance and release criteria

- Every sidebar route has a dedicated, authenticated destination and an explicit state.
- Each implemented live feature is connected only to a verified authorized API contract; each unsupported feature remains visibly `BLOCKED`.
- No browser-side token storage, frontend-only authorization, invented API, mock financial transaction, direct Ledger UI access, or fake history exists.
- Dashboard/account balance wording distinguishes posted from available and never derives one from the other.
- Transfer/cash results distinguish confirmed success, confirmed failure, and unknown/pending outcomes.
- Responsive layouts, keyboard operation, labels, focus visibility, error announcements, empty/loading states, and financial formatting pass the task validation.
- All three apps pass their test, lint, typecheck, and production build commands; protected-route and API denial behavior is exercised.
- Legacy routes remain available until replacement evidence and rollback readiness are approved.

## 9. Applied guidance and constraints

- Source of truth for this planning pass: current sidebar definitions, capability metadata, app routes, and `docs/reports/THREE-FRONTENDS-IMPLEMENTATION-REPORT.md`.
- The existing implementation report is historical evidence; T001 must re-check its backend claims against current code and contracts.
- No new backend endpoint is assumed. The user/role/branch/account/operations/audit and teller cash workflows require backend evidence before implementation is unblocked.
- Individual tasks use their separate plan files and must not be collapsed into one dashboard implementation.
