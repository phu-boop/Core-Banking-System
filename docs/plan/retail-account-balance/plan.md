# Implementation Plan: Retail Customer Posted Account Balance

**Status**: Implementation complete; authenticated browser E2E remains unverified.

## Goal

Display the posted Ledger balance beside each account in the authenticated customer's account list, without implying available balance or exposing another customer's data.

## Approved Scope and Constraints

- Implement `posted_ledger_balance` only, as selected by the user.
- Keep the existing account-list response unchanged; expose a separate Account Service balance read.
- Reuse the Ledger Service's existing internal balance endpoint as the sole source of truth.
- Check the caller's `account:read` `SELF` authorization before any Ledger call.
- Keep tokens and internal service URLs on the server side; the browser talks only to the same-origin frontend proxy.
- Preserve exact amounts as decimal strings across the API boundary.
- A Ledger failure or invalid response is an explicit unavailable state, never zero.
- Do not add available-balance, transaction-history, pending-transfer, hold, or mutation behavior.
- Do not query another service's database/schema.
- Production Ledger exposure and service-to-service authentication must be reviewed at the Phase 8 security/release gate. The existing `/internal` path is not itself an authorization control.

## Architecture and API Contract

### Read path

1. The frontend loads the existing customer-scoped account list.
2. Each account row requests `GET /api/accounts/{accountId}/balance` through the same-origin frontend proxy.
3. The proxy uses the server-held access token to call the Account Service.
4. The Account Service resolves the caller's Identity and verifies the account is readable by the caller's Party before calling Ledger.
5. Account Service calls the existing internal Ledger balance route using the existing server-side `LEDGER_BASE_URL`.
6. The frontend validates the response and renders the amount; on a failure it keeps the account visible and offers a retry.

### Account API

`GET /v1/accounts/{accountId}/balance`

Success response:

```json
{
  "accountId": "uuid",
  "currency": "VND",
  "postedBalance": "125000.00",
  "asOf": "2026-12-21T12:00:00Z"
}
```

- `postedBalance` is a decimal string; never convert it to a JavaScript `number`.
- `asOf` is the Ledger response timestamp.
- The endpoint returns the existing authorization/not-found outcomes for account access.
- Ledger unavailable, invalid, or malformed responses map to an explicit service-unavailable response.
- The UI label is **Số dư đã ghi sổ (Ledger)**, not “Số dư khả dụng”.

### Failure behavior

- `401` / `403`: preserve authentication/authorization meaning; do not retry as a service failure.
- `404`: account does not exist according to the Account Service.
- `503` or invalid upstream payload: show “Chưa tải được số dư” and a per-account retry button; do not show zero.
- Empty account list: preserve the existing empty state and issue no balance requests.

## Work Breakdown

### T001 - P1.1 Add Account Service Ledger balance reader and API

- **Status**: Complete.
- Add a typed Ledger balance client and configuration for its base URL.
- Validate the upstream response, account ID, currency, amount, and timestamp.
- Add the Account Service balance endpoint and ensure account authorization completes before the client is invoked.
- Map upstream failures explicitly without returning a success-shaped zero.
- Add focused tests for owned-account success, zero balance, cross-Party denial/no Ledger call, and upstream failure/malformed data.
- **Requirements**: REQ-002, REQ-003, REQ-004, REQ-005, REQ-008, REQ-009.
- **Depends on**: none.

### T002 - P1.2 Add same-origin frontend balance proxy and validation

- **Status**: Complete.
- Add a dynamic account-balance route using the existing server-side session/token and Account Service URL patterns.
- Validate the account ID and upstream response; keep token out of browser requests.
- Map authentication, authorization, not-found, invalid-response, and unavailable states distinctly.
- Add focused proxy/contract tests for valid decimal strings, zero, malformed payloads, and service failures.
- **Requirements**: REQ-001, REQ-004, REQ-005, REQ-006.
- **Depends on**: T001 API contract.

### T003 - P1.3 Render retryable posted balances in the customer account list

- **Status**: Complete.
- Add a balance state per account row (loading, loaded, unavailable).
- Render the posted balance, currency, and `asOf`; label it explicitly as posted Ledger balance.
- Keep the account list visible if one balance request fails and provide a per-account retry.
- Clear stale balance state when the active account list/session changes.
- Add focused UI/client tests for loaded, zero, and unavailable/retry states if the existing test setup supports the component; otherwise document the verified API/client coverage.
- **Requirements**: REQ-001, REQ-004, REQ-005, REQ-007, REQ-009.
- **Depends on**: T002 proxy contract.

### T004 - P1.4 Update documentation and verify the feature

- **Status**: Complete, with the authenticated browser journey pending a test identity/session.
- Update the retail account-list API/UI documentation with the new separate read path and its posted-only semantics.
- Run Account Service, Ledger Service, and frontend tests from their module roots.
- Run available build/type checks and inspect the final diff.
- Record test evidence and remaining service-to-service security caveat in the plan checkpoint.
- **Requirements**: REQ-001 through REQ-009.
- **Depends on**: T001, T002, T003.

## Requirement Mapping

| Requirement | Implementation / verification |
|---|---|
| REQ-001 | T002, T003; authenticated customer account-list flow |
| REQ-002 | T001; Identity principal/SELF scope tests |
| REQ-003 | T001; cross-Party test asserts Ledger client is not called |
| REQ-004 | T001, T002, T003; exact decimal/currency/asOf contract |
| REQ-005 | T001, T002, T003; zero, malformed, and unavailable cases |
| REQ-006 | T002; same-origin proxy and no browser bearer-token test |
| REQ-007 | T003; individual balance failure/retry does not hide account |
| REQ-008 | T001, T004; read-only endpoint and no state mutation |
| REQ-009 | T001, T003; posted-only label and exclusions |

## Testing Strategy

### App Type and Critical Journeys

- **appType**: Mixed application (Spring REST services plus a React/Next.js customer UI).
- **Critical journeys**:
  1. Authenticated customer loads own accounts and sees each posted balance, currency, and timestamp.
  2. Account with no posted entries displays a valid zero.
  3. Customer requests another Party's account balance and receives no balance; Ledger is not called.
  4. Ledger is unavailable or returns invalid data; account remains visible, balance is unavailable, retry is offered.
  5. Pending/unresolved transfer state does not become an available-balance adjustment or change posted Ledger balance.

### Primary Validation Stack

- **Service unit/integration**: Maven tests for Account and Ledger; Account tests use the existing PostgreSQL Testcontainers infrastructure and stub the cross-service HTTP boundary.
- **Upstream contract**: Spring `RestClient` contract tests against a local mock HTTP server; test 200/zero, malformed payload, and 5xx/connection failure without manual setup.
- **Frontend**: existing `node --test` suite from `frontend/`; add API proxy and balance-parser tests.
- **Browser**: Playwright against the running authenticated UI for the posted-balance journey if a test identity/session and local services are available. Node.js is available; attempt the browser capability independently from Docker. There is no discovered Playwright E2E suite to migrate.
- **Startup**: start the relevant services using the approved project launch workflow only after the API and UI tests pass.

### Fallback Matrix

| Capability | Primary | Fallback if its own prerequisite fails | Gap |
|---|---|---|---|
| Infrastructure | Docker-backed PostgreSQL/Testcontainers | Existing embedded/in-memory option only if PostgreSQL-specific SQL is not involved | Reduced production DB fidelity; Account Service's integration tests should prefer Docker |
| Browser | Playwright with authenticated test session | Frontend/API tests plus Account Service integration tests | Browser rendering and real login/session journey remain unverified |

Docker and Node/browser are independent. Docker unavailability does not justify skipping browser tests; Playwright unavailability does not justify replacing PostgreSQL-backed service tests.

### Environment and Test Data

- **Baseline verified**: Docker available; Node.js `v20.20.2`; Account Service 27 tests passed; Ledger Service 7 tests passed; frontend 46 tests passed.
- **Post-change verification**: Account Service 34 tests passed; Ledger Service 8 tests passed; frontend 50 tests passed; frontend lint and production build passed.
- **Database**: PostgreSQL via the existing Testcontainers setup for service integration tests.
- **Other services**: Identity and Party are mocked/stubbed for focused Account tests; Ledger is stubbed at the HTTP boundary in Account tests and tested separately against Ledger's own persistence integration tests.
- **Test data**: UUIDs generated per test; seed owned and non-owned accounts; insert posted ledger entries for persistence tests; clean using the existing test transaction/container lifecycle.
- **Authentication**: use test JWT/principal fixtures; include missing/invalid-token and cross-Party cases.
- **Legacy test assets**: discovered Account/Ledger Maven tests and frontend `node:test` suites; reuse as-is. No browser E2E suite was found.

### Test Execution Rules and Acceptance

- Every implementation task runs its module-level tests and reports pass/fail/skip counts.
- Required focused checks: account authorization before upstream lookup; exact decimal preservation; zero remains valid; upstream failure is not zero; frontend does not send bearer tokens; UI retry does not remove account.
- At final validation, produce at least three runnable test files covering distinct multi-step journeys across service, client/proxy, and UI/API layers. Each flow performs setup, action, verification, and cleanup; read-only feature persistence is verified by reading a seeded posted Ledger entry back through the balance path.
- A test command is PASS only with exit code 0. Record any unavailable browser capability with the exact command/error and corresponding gap.
- Final review confirms requirement traceability, no change to transfer semantics, no cross-schema access, and no credentials in browser output.
- **Browser evidence gap**: `curl http://localhost:3000/accounts` returned `307` to login. No authenticated test identity/session was available for an end-to-end account page check; service, proxy, UI helper, build, and lint tests passed.

## Checkpoints

1. **Plan approved**: semantics and boundaries recorded; baseline module suites pass.
2. **API complete**: Account Service authorizes then reads a validated Ledger balance; focused tests pass.
3. **UI complete**: same-origin proxy and retryable posted-balance display; frontend tests pass.
4. **Verified**: Account/Ledger/frontend suites pass; documentation and security caveat recorded.

## Open Risks

- The existing Ledger `/internal` route does not itself enforce service-to-service authentication. Network exposure and service authentication must be verified before production; this feature must never route the Ledger URL to the browser.
- The customer browser journey requires an authenticated test identity and running local stack; automated browser evidence may be unavailable in this environment.
