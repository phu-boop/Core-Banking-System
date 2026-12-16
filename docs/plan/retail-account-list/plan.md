# Implementation Plan: Retail Customer Account List

**Date**: 2026-12-10 | **Spec**: [feature-spec.md](../../specs/retail-account-list/feature-spec.md)

**Status**: Implemented

## Summary

Implement a read-only `GET /v1/accounts` endpoint that resolves the customer through Identity, checks the existing `account:read` `SELF` grant, and returns only that Party's account summaries with masked account numbers. Add a server-rendered `/accounts` page that displays the list and clearly distinguishes empty, unauthorized, and unavailable states.

The route and response shape are proposed in [api-contract.md](../../specs/retail-account-list/api-contract.md). No account mutation, balance, transaction history, or schema migration is in scope.

## Technical Context

**Language/Version**: Java/Spring Boot for Account Service; TypeScript/Next.js App Router for frontend.  
**Primary Dependencies**: Spring MVC, Spring Security OAuth2 Resource Server, `RestClient`, JDBC; Next.js, Auth.js, server-only fetch helpers.  
**Storage**: Existing `account_schema.account`; no new schema or table is required.  
**Testing**: Account Service integration tests with PostgreSQL Testcontainers; frontend `node:test`, lint, and Next.js build.  
**Target Platform**: Existing local Core Banking development environment.  
**Performance Goals**: No new latency SLO is specified. Use one bounded Identity lookup and one Party-scoped account query; do not add caching.  
**Constraints**:

- Account Service remains the owner of account reads and performs the owner Party filter.
- Identity remains authoritative for the migrated customer self-read authorization. The access token must be valid for Account Service and Identity Service.
- Do not accept client-selected Party scope, access another service's tables, or expose account data when Identity fails.
- Return only the defined account-summary fields; mask all but the final four account-number characters.
- Preserve `GET /v1/accounts/{accountId}` and all existing write operations without behavior changes.
- Keep this feature read-only; do not expose balances, transactions, or transfer actions.

## Constitution Check

No standalone project `constitution.md` was found. The plan follows the accepted project constraints in ADR-012 and ADR-013 and the feature-specific contract:

| Principle | Result | Evidence |
|---|---|---|
| Resource-owning service makes the final authorization decision | PASS | Account Service resolves Identity and filters by the resolved Party. |
| Caller-supplied scope is not an authorization authority | PASS | `GET /v1/accounts` has no Party ID input. |
| Identity lookup fails closed | PASS | Missing/inactive mapping or missing grant returns no account data; dependency failure stays an error. |
| Service owns its schema; no cross-schema access | PASS | Query remains in `account_schema`; no migration is planned. |
| No unsupported financial capability | PASS | Read-only account summary; no balance, transaction, or mutation behavior. |
| Banking identifiers are protected by default | PASS | Account numbers are masked in the response and UI. |

**Gate status**: Pass for planning. The proposed endpoint and response contract should be reviewed before implementation begins.

## Applied Guidelines

- **Guideline**: `core-banking-frontend`  
  **Rules Used**: server-render read-only data; keep bearer tokens server-side; validate API responses; mask account identifiers; provide explicit empty, unauthorized, and unavailable states; navigation does not replace backend authorization.  
  **References**: `skills/core-banking-frontend/references/nextjs-coding-standards.md`, `skills/core-banking-frontend/references/ui-guidelines.md`, `skills/core-banking-frontend/references/design-system.md`.
- No matching technology migration/transformation guideline was found.

## Implementation Steps

### Phase 1 — Foundational: Account-owned secure list endpoint

#### Step 1.1: Add the account-list response and Party-owned lookup

- **Requirements**: REQ-001, REQ-002, REQ-005, REQ-009
- **Design inputs**: `docs/specs/retail-account-list/feature-spec.md`; `docs/specs/retail-account-list/api-contract.md`
- **Description**: Add a dedicated list response and summary projection that do not expose `partyId`, timestamps, or an unmasked account number. Extend the Account repository with a read-only lookup by Party ID. Do not change the existing account response or add a database migration.

#### Step 1.2: Enforce Identity scope and expose the list endpoint

- **Requirements**: REQ-001, REQ-003, REQ-004, REQ-008, REQ-009
- **Design inputs**: API contract `GET /v1/accounts`; ADR-013; current `AccountAuthorizationService` and `IdentityPrincipalClient`
- **Description**: Resolve the active principal once, require `account:read` with `SELF` scope matching its Party ID, and use that Party ID for the owner query. Add `GET /v1/accounts`; return only masked summaries and an empty array for a successful no-account result. Keep Identity errors fail-closed and preserve the existing account-by-ID path.

### Phase 2 — User Story 1 (P1): View my accounts

#### Step 2.1: Add a server-side Account API client

- **Requirements**: REQ-003, REQ-006, REQ-007, REQ-009
- **Design inputs**: API contract response and error behavior; existing Identity server-only API helper pattern
- **Description**: Add a typed frontend Account API boundary that obtains the service URL from `ACCOUNT_API_BASE_URL`, applies the existing secure-URL policy, forwards the access token server-side, disables response caching, and distinguishes successful, forbidden, unauthorized, invalid-response, and unavailable outcomes.

#### Step 2.2: Add the customer account-list page and navigation

- **Requirements**: REQ-001, REQ-002, REQ-005, REQ-008, REQ-009
- **Design inputs**: P1 account-list contract; Core Banking frontend design system
- **Description**: Add a server-rendered `/accounts` page and enable the existing “Tài khoản” navigation item. Display masked account number, account type, currency, and status; include all owned statuses; show an empty state for a successful empty response. Do not add balance or transaction summaries.

### Phase 3 — User Story 2 (P2): Understand access and service problems

#### Step 3.1: Render explicit error and retry states

- **Requirements**: REQ-004, REQ-006, REQ-007
- **Design inputs**: Feature specification edge cases; Account API client result states
- **Description**: Distinguish an expired/unauthorized session, a denied Identity mapping or grant, and a temporary Account/Identity dependency failure. Add a retry action for recoverable failures; never render those outcomes as an empty successful list or retain another user's data.

### Phase 4 — Cross-cutting: Documentation and verification

#### Step 4.1: Update documentation and verify the feature

- **Requirements**: REQ-001 through REQ-009
- **Design inputs**: Feature specification, API contract, existing Account/Identity authorization ADRs
- **Description**: Document the new endpoint, configuration, customer UI behavior, and current-system capability. Run focused Account Service and frontend tests, lint, and build. Verify the local customer journey with a mapped customer and confirm a different Party's accounts are never returned.

## Project Structure

```text
services/account-service/src/main/java/com/banking/platform/account/
  application/AccountAuthorizationService.java       # extend Identity SELF authorization
  application/AccountService.java                    # list and project masked summaries
  application/port/out/AccountRepository.java        # Party-owned lookup contract
  domain/AccountListResponse.java                    # list response
  domain/AccountSummaryResponse.java                 # customer-safe account projection
  persistence/JdbcAccountRepository.java             # account_schema owner query
  web/AccountController.java                         # GET /v1/accounts
  test/.../AccountEndpointIntegrationTests.java      # authorization and response coverage
frontend/
  .env.example                                       # ACCOUNT_API_BASE_URL
  src/app/accounts/page.tsx                          # server-rendered customer view
  src/lib/account-api.ts                             # server-only endpoint/config wrapper
  src/lib/account-api-core.mjs                       # typed-response parsing and fetch outcomes
  src/lib/navigation.mjs                             # enable Tài khoản route
  test/account-api.test.mjs                          # API boundary tests
  test/navigation.test.mjs                            # navigation availability assertion
docs/specs/retail-account-list/
  feature-spec.md
  api-contract.md
docs/architecture/CURRENT_SYSTEM_GUIDE.vi.md
frontend/README.md
```

## Testing Strategy

- **appType**: Server-rendered web page backed by a REST API.
- **Critical user journeys**:
  1. Active customer with the required `SELF` grant sees only their own accounts.
  2. Customer with no accounts sees a successful empty state.
  3. Customer sees owned blocked/inactive accounts with their actual status.
  4. Unmapped, inactive, Party-less, or ungranted identity receives no account data.
  5. Identity/Account unavailability displays a recoverable error, not an empty list.
- **primaryValidationStack**: Account Service JUnit/Spring integration tests with PostgreSQL Testcontainers; frontend Node test runner plus ESLint and Next.js production build.
- **fallbackMatrix**:
  - `infra-tier`: PostgreSQL Testcontainers → no substitute in this plan. Prerequisite: Docker. If Docker is unavailable, database integration acceptance remains unverified.
  - `browser-tier`: local Next.js server and manual browser journey → build and server-side helper tests. Prerequisite: Node.js and local Keycloak/Identity/Account services for end-to-end verification.
- **Environment requirements**: Java/Maven; Node.js/npm; Docker for PostgreSQL integration tests; local Keycloak and mapped test customer for end-to-end verification.
- **knownGaps**: No browser automation dependency currently exists; keyboard/mobile behavior needs manual verification unless browser automation is added in a separate approved scope.
- **Test data strategy**: Use isolated UUID Party/account records in integration tests; keep the fixed Retail Seed persona for local end-to-end verification only.
- **Acceptance criteria**: Every REQ scenario passes; unauthorized and unavailable paths return no account data; the API exposes only masked account identifiers; existing account-by-ID and mutation tests remain green.
- **Validation review expectations**: Confirm no client-supplied Party scope, no token exposure in browser code/logs, no success-shaped fallback, no balances/transactions, and no regression to existing account endpoints.

## Complexity Tracking

No constitution violations or additional architectural layers are proposed.

## Requirement Mapping

| REQ ID | Description | Plan Items | Implementation Evidence |
|--------|-------------|------------|------------------------|
| REQ-001 | View every own account | 1.1, 1.2, 2.2, 4.1 | `AccountRepository.java`, `AccountController.java`, `accounts/page.tsx` |
| REQ-002 | Show masked number, type, currency, status | 1.1, 1.2, 2.2 | `AccountSummaryResponse.java`, `AccountService.java`, `accounts/page.tsx` |
| REQ-003 | Derive Party from trusted Identity principal | 1.2, 2.1 | `AccountAuthorizationService.java`, `account-api.ts` |
| REQ-004 | Deny missing mapping/Party/grant | 1.2, 3.1 | `AccountAuthorizationService.java`, `AccountEndpointIntegrationTests.java`, `accounts/page.tsx` |
| REQ-005 | Include owned accounts regardless of status | 1.1, 2.2 | `JdbcAccountRepository.java`, `AccountEndpointIntegrationTests.java` |
| REQ-006 | Distinguish empty from failure | 2.1, 3.1 | `account-api-core.mjs`, `accounts/page.tsx`, `account-api.test.mjs` |
| REQ-007 | Retry recoverable errors without empty fallback | 2.1, 3.1 | `account-api-core.mjs`, `accounts/page.tsx`, `account-api.test.mjs` |
| REQ-008 | Keep feature read-only | 1.2, 2.2 | `AccountController.java`, `accounts/page.tsx` |
| REQ-009 | No full number, balance, transaction, or other-Party data | 1.1, 1.2, 2.2, 4.1 | `AccountSummaryResponse.java`, `AccountService.java`, endpoint tests, `accounts/page.tsx` |

## Task Breakdown

### Phase 1 — Foundational

- [x] T001 [P] [Plan:1.1] Add `AccountListResponse.java` and `AccountSummaryResponse.java` under `services/account-service/src/main/java/com/banking/platform/account/domain/`; expose only account ID, masked account number, type, currency, and status.
- [x] T002 [P] [Plan:1.1] Add `findByPartyId(UUID partyId)` to `services/account-service/src/main/java/com/banking/platform/account/application/port/out/AccountRepository.java` and implement it in `services/account-service/src/main/java/com/banking/platform/account/persistence/JdbcAccountRepository.java` using only `account_schema.account`.
- [x] T003 [Plan:1.2] Extend `services/account-service/src/main/java/com/banking/platform/account/application/AccountAuthorizationService.java` with a list authorization method that resolves Identity once, requires matching `account:read` `SELF` grant and non-null Party ID, and returns that trusted Party ID; add focused cases to `services/account-service/src/test/java/com/banking/platform/account/application/AccountAuthorizationServiceTests.java`.
- [x] T004 [Plan:1.2] Add Account Service list projection/masking in `services/account-service/src/main/java/com/banking/platform/account/application/AccountService.java` and expose `GET /v1/accounts` in `services/account-service/src/main/java/com/banking/platform/account/web/AccountController.java`; do not accept Party ID from the request.
- [x] T005 [Plan:1.2] Extend `services/account-service/src/test/java/com/banking/platform/account/web/AccountEndpointIntegrationTests.java` to verify own-Party filtering, masked fields, blocked-account inclusion, successful empty results, missing grant denial, unavailable Identity failure, and unchanged account-by-ID behavior.

### Phase 2 — User Story 1: View my accounts

- [x] T006 [Plan:2.1] Add the server-only Account API client and response parser in `frontend/src/lib/account-api.ts` and `frontend/src/lib/account-api-core.mjs`; use `ACCOUNT_API_BASE_URL`, the existing `validateSecureUrl` policy, bearer forwarding, `cache: "no-store"`, and typed failure outcomes; add `frontend/test/account-api.test.mjs` and document the setting in `frontend/.env.example`.
- [x] T007 [Plan:2.2] Add the server-rendered customer page `frontend/src/app/accounts/page.tsx`, enable the “Tài khoản” item in `frontend/src/lib/navigation.mjs`, and update `frontend/test/navigation.test.mjs`; show only the masked account summary and a distinct successful empty state.

### Phase 3 — User Story 2: Understand access and service problems

- [x] T008 [Plan:3.1] Extend `frontend/src/app/accounts/page.tsx` to render distinct unauthorized, forbidden, invalid-response, and unavailable states; add a retry action for recoverable failures and ensure failures never render as an empty list.

### Phase 4 — Cross-cutting verification

- [x] T009 [Plan:4.1] Update `frontend/README.md` and `docs/architecture/CURRENT_SYSTEM_GUIDE.vi.md` with the account-list capability, required server-side Account API configuration, and the feature's read-only/security limits.
- [ ] T010 [Plan:4.1] Run `./mvnw -f services/account-service/pom.xml verify`; run `npm test`, `npm run lint`, and `npm run build` from `frontend/`; then verify the local mapped-customer journey and denied cross-Party access.
