# Implementation Plan: Retail Transfer User Interface

**Date:** 2026-12-15
**Status:** Implemented; authenticated end-to-end verification is still gated on local service and grant setup.
**Source request:** Add a usable Internet Banking UI for the already implemented retail internal transfer APIs.

## Summary

Add a customer-facing retail transfer journey in the existing Next.js workspace:

1. Load the customer's own active accounts through the existing server-side Account API.
2. Let the customer choose source and destination accounts, enter a VND amount, review the request, then submit it.
3. Show backend-confirmed `ACCEPTED`, `PROCESSING`, `SETTLED`, or `FAILED` states without fabricating success.
4. Support reconciliation for `PROCESSING`, idempotent retries, and explicit recoverable/error states.
5. Keep the access token and service URLs in server-side Next.js code only.

This plan does not implement interbank transfers, Teller operations, Corporate approval, overdrafts, fees, limits, scheduled transfers, transfer history, reversal, or a direct browser-to-service connection.

## Technical Context

- **Frontend:** Next.js 16 App Router, React 19, TypeScript.
- **Backend:** Spring Boot retail transfer, Account, Identity and Ledger services.
- **Confirmed endpoint:** `POST /v1/transfers/internal`.
- **Confirmed read/reconcile endpoint:** `POST /v1/transfers/internal/{transferId}/reconcile` and `GET /v1/transfers/internal/{transferId}`.
- **Account data source:** same-origin `GET /api/accounts`, backed by `ACCOUNT_API_BASE_URL`.
- **Money:** decimal input only; VND; no floating-point arithmetic.
- **Authentication:** Auth.js/Keycloak access token stays in the server session.
- **Idempotency:** browser retries reuse one stable `Idempotency-Key` for the same reviewed payload.
- **Ambiguous outcome:** `PROCESSING` means outcome is unresolved and must not be presented as failure or success.
- **Project constraint:** the frontend and browser must never provide authorization as a substitute for backend enforcement.

## Constitution Check

The repository has no standalone `constitution.md`. The accepted constraints below are treated as project rules.

| Principle | Plan result |
|---|---|
| Resource-owning services enforce authorization | PASS: Transfer calls the backend and forwards the authenticated access token; UI checks are only UX. |
| Identity is authoritative for migrated grants | PASS: backend `transfer:submit SELF` remains required; UI does not infer permission from claims. |
| Caller-supplied Party or account scope is not trusted | PASS: source/destination accounts are selected from the server-returned own-Party account list and revalidated by backend. |
| Ledger is the financial authority | PASS: UI never calculates an available balance or confirms posting from local state. |
| Exact money | PASS: amount is parsed as decimal string and sent in JSON; VND has no decimal-value arithmetic. |
| Unknown outcomes fail safely | PASS: timeout/unresolved journal remains `PROCESSING` and offers reconciliation. |
| Secrets stay server-side | PASS: no access token or service credential is exposed to browser code or logs. |
| No unsupported financial capability | PASS: no balance edit, reversal, overdraft, fee or interbank action is exposed. |

## Applied Guidelines

- **Guideline:** `core-banking-frontend`
- **Rules used:** server-only API access, stepwise financial confirmation, token secrecy, decimal-string money, explicit loading/empty/error states, backend-confirmed status only, responsive and accessible controls.
- **References:** `skills/core-banking-frontend/references/ui-guidelines.md`, `skills/core-banking-frontend/references/nextjs-coding-standards.md`, `skills/core-banking-frontend/references/design-system.md`.
- **Migration guideline:** not applicable. This is a brownfield Next.js feature addition, not a framework or technology migration.

## Resolved Plan Decisions

1. **First UI scope:** customer retail internal transfer only.
2. **Account selection:** use the existing account list API; show only ACTIVE accounts as selectable, while preserving a clear notice if no eligible accounts exist.
3. **Destination:** only an owned account from the customer's own Party. Cross-party beneficiary entry is deferred because the backend does not expose an approved customer beneficiary contract.
4. **Processing branch:** first executable local slice requires an approved server-side processing-branch configuration. The frontend must not accept a browser-supplied branch ID for authorization.
5. **Result semantics:** only backend returned status values are rendered. `PROCESSING` provides reconcile/retry actions; `SETTLED` is the only customer completion state.
6. **Retry key:** the UI generates one UUID key per reviewed submit payload and reuses it for the same in-flight or replayed submission. A changed review payload generates a new key.
7. **Out-of-scope balances:** account list and transfer UI will not fabricate or display an authoritative balance. Insufficient funds is reported from the transfer API only.

## Implementation Steps

### Step 1: [Cross-cutting] Normalize requirements and runtime gates
- **Requirements:** REQ-UI-001, REQ-UI-002, REQ-RT-001, REQ-RT-007
- **Design inputs:** retail transfer plan/research, API contracts, ADR-013, ADR-014
- **Description:** Confirm the UI is gated on a working customer `transfer:submit SELF` grant, account audience/grant data and a runtime processing-branch configuration. Add no browser permission logic that bypasses backend checks.

### Step 2: [Cross-cutting] Define typed server-side transfer API boundary
- **Requirements:** REQ-UI-003, REQ-UI-004, REQ-UI-005, REQ-RT-005, REQ-RT-006
- **Design inputs:** `RetailTransferRequest`, `RetailTransferRecord`, `TransferStatus`, existing account API helpers
- **Description:** Add one server-only transfer client and strict response parser for submit/read/reconcile outcomes. Map HTTP 400/422/409/401/403/404/503/timeouts to explicit UI states. Never convert timeout or unknown service state into `FAILED`.

### Step 3: [G1] Add same-origin Next.js transfer routes
- **Requirements:** REQ-UI-003, REQ-UI-004, REQ-UI-006
- **Design inputs:** existing `/api/accounts` route pattern
- **Description:** Add `POST /api/transfers/internal`, `GET /api/transfers/internal/{transferId}`, and `POST /api/transfers/internal/{transferId}/reconcile`. Read the Auth.js session token server-side, validate request fields, configure the transfer service URL, and forward `Idempotency-Key` plus `Authorization`.

### Step 4: [G2] Build transfer page and review flow
- **Requirements:** REQ-UI-001, REQ-UI-002, REQ-UI-007, REQ-UI-008
- **Design inputs:** account list UI, Core Banking design system
- **Description:** Add `/transfers/internal` with source account, destination account, VND amount and submit review. Restrict selectable accounts to own ACTIVE accounts. Show source/destination as account summaries and mask identifiers. Prevent equal source/destination IDs.

### Step 5: [G2] Implement confirmation and immutable submit guard
- **Requirements:** REQ-UI-008, REQ-UI-009, REQ-RT-005
- **Design inputs:** transfer API idempotency contract
- **Description:** Add review and explicit final confirmation before mutation. Disable duplicate submit while pending and keep the same Idempotency-Key for a replayed submission. Generate a new key only after a payload changes.

### Step 6: [G2] Render backend-confirmed result states
- **Requirements:** REQ-UI-005, REQ-UI-010, REQ-RT-006
- **Design inputs:** `TransferStatus`, API error behavior
- **Description:** Render backend states and references:
  - `SETTLED`: completed receipt only with returned IDs.
  - `PROCESSING`: unresolved state with reconcile action.
  - `FAILED`: backend-confirmed failure only.
  - `ACCEPTED`: accepted but not yet settled.
  - `PENDING_APPROVAL`/Corporate states: no customer retail action is permitted; show unsupported result and do not claim settlement.

### Step 7: [G1] Add reconcile and read polling controls
- **Requirements:** REQ-UI-010, REQ-RT-006, REQ-RT-009
- **Design inputs:** operation-key reconcile contract
- **Description:** Add manual reconcile and a bounded, user-visible refresh flow for `PROCESSING`. Stop reconciliation when `SETTLED` or `FAILED` is confirmed. Do not show failure when Ledger lookup is unavailable or 404 remains unresolved.

### Step 8: [G2] Add navigation, responsive layout and accessibility
- **Requirements:** REQ-UI-007, REQ-UI-011
- **Design inputs:** existing sidebar/navigation and design system
- **Description:** Replace the disabled `Giao dịch` navigation item with a `/transfers/internal` link. Add mobile layout, keyboard operation, visible focus, labelled fields, semantic status text and no color-only status.

### Step 9: [Cross-cutting] Verification and documentation
- **Requirements:** REQ-UI-001 through REQ-UI-012, REQ-RT-001 through REQ-RT-010
- **Design inputs:** existing backend tests and API contracts
- **Description:** Update `.env.example`, frontend README and current-system guide. Run Node tests, lint, build and local end-to-end verification across Account, Transfer and Ledger.

## Project Structure

```text
frontend/src/app/
  api/transfers/
    internal/[transferId]/reconcile/route.ts
    internal/[transferId]/route.ts
    internal/route.ts
  transfers/
    internal/page.tsx
    internal/transfer-form-client.tsx

frontend/src/lib/
  transfer-api.ts
  transfer-api-core.mjs
  transfer-presentation.mjs

frontend/test/
  transfer-api.test.mjs
  transfer-presentation.test.mjs
  transfer-route.test.mjs

frontend/.env.example
frontend/README.md
docs/architecture/CURRENT_SYSTEM_GUIDE.vi.md
docs/api/API-CONTRACTS.md
```

## Testing Strategy

- **Primary stack:** frontend `node:test`, ESLint and Next.js build; Playwright only if an existing approved browser dependency is added.
- **Critical journeys:**
  1. Active own-Party ACTIVE accounts populate source/destination selectors.
  2. Review cannot submit with same source/destination, invalid VND amount or missing branch config.
  3. Confirmed `SETTLED` response shows transfer ID, transaction ID and optional Ledger journal ID.
  4. Confirmed `PROCESSING` remains unresolved and reconcile can return `SETTLED`.
  5. Ledger/Transfer unavailable maps to retryable error, not success or failed state.
  6. Insufficient funds, blocked account, unowned account and conflict return distinct backend errors.
  7. Retrying the same payload keeps the Idempotency-Key and changed payload changes the key.
  8. Sign-out or expired token denies submission and hides prior-user transfer result state.
- **Environment:** Docker/local PostgreSQL, Keycloak, Identity, Account, Transfer and Ledger services.
- **Fallback:** build/unit tests can verify mapping and rendering; browser E2E requires all services and the local retail seed.
- **Acceptance:** no browser secret, no success-shaped timeout, no fabricated balance/fee/status, no cross-party account option and no unauthorized mutation.

## Task Breakdown

### Phase 1 - Setup and contract prerequisites
- [x] T001 [Plan:1.1] Confirm/record runtime prerequisites in `docs/plan/frontend-retail-transfer-ui/research.md`: customer `transfer:submit SELF` grant, `account:read`, account/branch audience data and local `TRANSFER_PROCESSING_BRANCH_ID`.
- [x] T002 [Plan:1.1] Add `TRANSFER_API_BASE_URL` and a server-only processing-branch setting to `frontend/.env.example`; document which values are mandatory and which are local-only.
- [x] T003 [Plan:2.1] Add strict transfer DTO/result types in `frontend/src/lib/transfer-api.ts` and `frontend/src/lib/transfer-api-core.mjs`, including every status/HTTP outcome represented by the backend contract.
- [x] T004 [P] [Plan:2.1] Add parser tests in `frontend/test/transfer-api.test.mjs` for settled, processing, failed, insufficient-funds, conflict, unauthorized, forbidden and unavailable responses.

### Phase 2 - Foundational server API proxy
- [x] T005 [Plan:3.1] Add `frontend/src/app/api/transfers/internal/route.ts` to validate the session token, send `POST /v1/transfers/internal`, preserve `Idempotency-Key`, and return typed same-origin JSON.
- [x] T006 [P] [Plan:3.1] Add `frontend/src/app/api/transfers/internal/[transferId]/route.ts` for owner-safe transfer reads.
- [x] T007 [P] [Plan:3.1] Add `frontend/src/app/api/transfers/internal/[transferId]/reconcile/route.ts` for reconcile requests.
- [x] T008 [Plan:3.1] Add route tests covering missing token/configuration, secure URL policy, timeout, 401/403/422/409 and reconciliation 404.

### Phase 3 - User Story 1: Submit a retail internal transfer
- [x] T009 [US1] [Plan:4.1] Add `frontend/src/app/transfers/internal/page.tsx` with server authentication and server-side account loading.
- [x] T010 [P] [US1] [Plan:4.1] Add `frontend/src/app/transfers/internal/transfer-form-client.tsx` with source/destination selectors, VND amount input and validation.
- [x] T011 [US1] [Plan:4.1] Filter account selectors to successful own-Party ACTIVE account responses and render a clear no-eligible-account state.
- [x] T012 [US1] [Plan:5.1] Implement review and explicit confirmation before submit; prevent duplicate in-flight submissions and preserve payload/key association.
- [x] T013 [US1] [Plan:5.1] Map insufficient funds, blocked/closed account, unowned account, invalid amount/currency and idempotency conflict to actionable UI messages.
- [x] T014 [P] [US1] [Plan:8.1] Enable the `Giao dịch` navigation item and route it to `/transfers/internal`.

### Phase 4 - User Story 2: Resolve processing outcome
- [x] T015 [US2] [Plan:6.1] Add result rendering for `ACCEPTED`, `PROCESSING`, `SETTLED` and backend-confirmed `FAILED` states.
- [x] T016 [US2] [Plan:7.1] Add manual reconcile controls and bounded refresh behavior for `PROCESSING`; never label unavailable Ledger lookup as failure.
- [x] T017 [US2] [Plan:6.1] Display only backend-returned transfer, transaction and journal references in copyable metadata.
- [x] T018 [P] [Plan:6.1] Add presentation tests for every status and no-false-success timeout behavior.

### Phase 5 - Accessibility, verification and documentation
- [x] T019 [Plan:8.1] Add responsive styles and WCAG AA labels/focus/status text in `frontend/src/app/globals.css` and transfer components.
- [ ] T020 [P] [Plan:9.1] Add tests for mobile rendering assumptions, keyboard submit, sign-out and stale prior-user result isolation.
- [x] T021 [Plan:9.1] Update `frontend/README.md`, `docs/api/API-CONTRACTS.md` and `docs/architecture/CURRENT_SYSTEM_GUIDE.vi.md` with the UI boundary and local setup.
- [x] T022 [Plan:9.1] Run `npm test`, `npm run lint` and `npm run build`; probe transfer-route authentication and same-origin guards.
- [ ] T023 [Plan:9.1] Run local E2E: own-account submit, insufficient funds, processing reconcile, conflict replay and sign-out/expired session.

**Implementation gate:** T001–T019 and T021–T022 are complete. T020 and T023 remain open: there is no configured approved processing branch/customer transfer grant or running Identity, Account, Transfer and Ledger stack for an authenticated local journey. The route-level probes verified same-origin rejection and unauthenticated denial; they do not substitute for customer E2E evidence. A specific insufficient-funds reason is not returned on the current Transfer `FAILED` response; see [research.md](./research.md).

## Complexity Tracking

| Open item | Why it is needed | Decision for this plan |
|---|---|---|
| Processing branch source | Retail request requires `processingBranchId`; customer UI has no confirmed branch mapping contract | MVP local UI receives a server-only configured branch ID; production remains gated until approved customer/branch mapping exists. |
| Transfer grant publication | Current backend may require `transfer:submit` and account/branch scope | Verify and provision only before runtime UI E2E; do not weaken backend authorization for the demo. |
| Transfer history/list API | The UI has no confirmed list endpoint | MVP supports submit, read by ID and reconcile; no transaction history page. |
| Balance display | Ledger exposes a balance endpoint but UI contract is not customer-shaped or currently session-authorized | Do not display balance until a reviewed customer account-detail contract exists. |

## Requirement Mapping

| REQ ID | Description | Plan Items | Implementation Evidence |
|---|---|---|---|
| REQ-UI-001 | Customer can open a retail transfer screen from authenticated navigation | P1.1, P4.1, P8.1 | `/transfers/internal/page.tsx`, navigation |
| REQ-UI-002 | Source/destination choices come only from own-Party account API | P1.1, P4.1 | account proxy, account selectors |
| REQ-UI-003 | Browser never receives tokens or service credentials | P2.1, P3.1 | same-origin API routes, server-only clients |
| REQ-UI-004 | API proxy preserves idempotency and validates server-side session | P2.1, P3.1 | submit route, Idempotency-Key |
| REQ-UI-005 | UI maps backend states/errors without success-shaped fallback | P2.1, P6.1, P7.1 | transfer result parser/presentation |
| REQ-UI-006 | Processing branch is server-controlled and no browser authority is invented | P1.1, P3.1 | server config and submit payload |
| REQ-UI-007 | UI is responsive, accessible and consistent with existing shell | P4.1, P8.1 | page/components/styles |
| REQ-UI-008 | Financial submit requires review and explicit confirmation | P5.1 | review state and submit guard |
| REQ-UI-009 | Same payload retries preserve key; changed payload creates a new key | P5.1 | submit guard/key manager |
| REQ-UI-010 | Processing remains unresolved until reconcile/read confirms backend state | P6.1, P7.1 | reconcile route/result UI |
| REQ-UI-011 | No balance, fee or unsupported status is fabricated | P4.1, P6.1 | account/transfer presentation |
| REQ-UI-012 | Sign-out/expired session leaves no prior-user result | P3.1, P9.1 | server auth/session tests |
| REQ-RT-001 | Submit requires Identity-authoritative retail authorization | P1.1 | backend grant checks/runtime verification |
| REQ-RT-005 | Replay/conflict behavior remains payload-safe | P2.1, P5.1 | Idempotency-Key forwarding/review |
| REQ-RT-006 | Timeout/unknown is `PROCESSING` and settle requires verified reconciliation | P2.1, P6.1, P7.1 | processing/reconcile UI |
| REQ-RT-007 | Positive VND amount and distinct accounts are enforced | P4.1, P5.1 | form validation plus backend enforcement |
| REQ-RT-009 | Read/reconcile remain owner-authorized | P3.1, P7.1 | same-origin read/reconcile routes |

