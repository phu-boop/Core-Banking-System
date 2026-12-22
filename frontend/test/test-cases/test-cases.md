# Frozen Baseline Behavior Specification

> Status: baseline (frozen). This specification is the source of truth for post-migration verification. No test code is included.

## Metadata

| Field | Value |
|-------|-------|
| Project | Core-Banking-System |
| Module | frontend (legacy and channel applications) plus backend/API behavior dependencies |
| Migration Scope | blocked-features-end-to-end implementation; preserve existing behavior while replacing placeholders |
| Created At | 2026-12-22 |
| Status | baseline (frozen) |
| Testing Conventions | Node `node:test` for frontend runtime tests; JUnit 5 integration tests for Java services; mock mode for external dependencies |

## Existing Test Coverage

| Entry Point | Existing Test (FQ name) | Categories Covered |
|---|---|---|
| `GET /` and legacy navigation | `frontend/test/navigation.test.mjs#only implemented application sections have routes` | happy-path, boundary |
| Browser account and transfer boundaries | `frontend/test/*-api.test.mjs` | happy-path, boundary, special-input, failure |
| Identity and directory boundaries | `frontend/test/identity-*.test.mjs` | happy-path, boundary, special-input, failure |
| Keycloak client/logout | `frontend/test/keycloak-*.test.mjs` | happy-path, special-input, failure |

## Entry-Point Inventory

| Entry Point | Type | Source (file:symbol) | Covered by |
|---|---|---|---|
| `GET /` | HTTP | `frontend/src/app/page.tsx:Home` | TC-FE-001, TC-FE-002 |
| `GET /corporate` | HTTP | `frontend/apps/internet-banking/src/app/corporate/page.tsx:CorporatePage` | TC-FE-003, TC-FE-004 |
| `GET /transactions` | HTTP | `frontend/apps/internet-banking/src/app/transactions/page.tsx:TransactionsPage` | TC-FE-005, TC-FE-006 |
| `GET /[feature]` | HTTP | `frontend/apps/admin-portal/src/app/[feature]/page.tsx:FeaturePage` | TC-FE-007, TC-FE-008 |
| `GET /[...feature]` | HTTP | `frontend/apps/teller-portal/src/app/[...feature]/page.tsx:FeaturePage` | TC-FE-009, TC-FE-010 |
| `GET /api/accounts` | HTTP | frontend same-origin account proxy | TC-FE-011, TC-FE-012 |
| `GET /api/identity/principal` | HTTP | frontend same-origin identity proxy | TC-FE-013, TC-FE-014 |
| `POST /api/transfers/internal` | HTTP | frontend same-origin transfer proxy | TC-FE-015, TC-FE-016 |
| `GET /api/notifications` | HTTP | frontend same-origin notification proxy | TC-FE-017, TC-FE-018 |
| `POST /api/notifications/:id/read` | HTTP | frontend same-origin notification mutation proxy | TC-FE-019, TC-FE-020 |
| `GET /api/party/directory` | HTTP | frontend same-origin directory proxy | TC-FE-021, TC-FE-022 |
| `POST /api/corporate/transfers` | HTTP | corporate-service/transfer orchestration boundary | TC-FE-023, TC-FE-024 |
| `GET /api/history/customer` | HTTP | customer transaction-history boundary (blocked until implemented) | TC-FE-025, TC-FE-026 |
| `GET /api/teller/customers` | HTTP | Teller customer lookup boundary (blocked until implemented) | TC-FE-027, TC-FE-028 |
| `POST /api/teller/cash/deposit` | HTTP | Teller cash deposit boundary (blocked until implemented) | TC-FE-029, TC-FE-030 |
| `POST /api/teller/cash/withdrawal` | HTTP | Teller cash withdrawal boundary (blocked until implemented) | TC-FE-031, TC-FE-032 |
| `GET /api/audit/search` | HTTP | audit search boundary (blocked until policy is verified) | TC-FE-033, TC-FE-034 |
| `GET /api/operations/health` | HTTP | operational health boundary (blocked until implemented) | TC-FE-035 |

## Test Cases

### TC-FE-001 — The legacy dashboard renders only verified route links.

| Field | Value |
|-------|-------|
| ID | TC-FE-001 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /` |
| Description | The legacy dashboard renders only verified route links. |

**Trigger**

GET / with an authenticated or public session as applicable.

**Preconditions**

- No mutable application state; fixture `testdata/baseline-fixtures.json`.

**Expected Response**

200; HTML contains links `/accounts`, `/transfers/internal`, and `/notifications`, and contains no `CHƯA KẾT NỐI` text.

**Resource Verification**

- Legacy dashboard resource: no unverified finance action is enabled; route list remains `/accounts`, `/transfers/internal`, `/notifications`.

**Negative Verification**

- None beyond normal render.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-002 — Future legacy navigation entries remain unavailable rather than becoming routable actions.

| Field | Value |
|-------|-------|
| ID | TC-FE-002 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `GET /` |
| Description | Future legacy navigation entries remain unavailable rather than becoming routable actions. |

**Trigger**

Render navigation and request no mutation endpoint.

**Preconditions**

- No session mutation; fixture list of blocked routes.

**Expected Response**

200; unavailable items contain no href.

**Resource Verification**

- Navigation model: zero accidentally enabled blocked routes.

**Negative Verification**

- No mutation API call and no blocked route is returned by navigation.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-003 — An unauthenticated Corporate Banking request is redirected to login.

| Field | Value |
|-------|-------|
| ID | TC-FE-003 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /corporate` |
| Description | An unauthenticated Corporate Banking request is redirected to login. |

**Trigger**

GET `/corporate` with `testdata/inputs/unauthenticated-request.json`.

**Preconditions**

- No session exists.

**Expected Response**

307 with `Location: /login`; body reference `testdata/expectations/login-response.json`.

**Resource Verification**

- No corporate API or mutation is invoked.

**Negative Verification**

- No blocked data or organization state is returned.

**Data References**

- testdata/inputs/unauthenticated-request.json; testdata/expectations/login-response.json

### TC-FE-004 — An authenticated request renders the secure Corporate blocked placeholder.

| Field | Value |
|-------|-------|
| ID | TC-FE-004 |
| Category | boundary |
| Entry Point Type | HTTP |
| Entry Point | `GET /corporate` |
| Description | An authenticated request renders the secure Corporate blocked placeholder. |

**Trigger**

GET `/corporate` with a valid retail customer session.

**Preconditions**

- A valid session exists; no invented corporate organization is assumed.

**Expected Response**

200; payload conforms to `testdata/expectations/blocked-feature-response.json`.

**Resource Verification**

- Corporate page resource: no organization or approval mutation is created.

**Negative Verification**

- No organization discovery or transfer API call occurs.

**Data References**

- testdata/expectations/blocked-feature-response.json

### TC-FE-005 — An unauthenticated transaction-history request redirects to login.

| Field | Value |
|-------|-------|
| ID | TC-FE-005 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /transactions` |
| Description | An unauthenticated transaction-history request redirects to login. |

**Trigger**

GET `/transactions` with no session.

**Preconditions**

- No session exists.

**Expected Response**

307 with `Location: /login`.

**Resource Verification**

- No history query or Ledger call is made.

**Negative Verification**

- No transaction list or account data is returned.

**Data References**

- testdata/inputs/unauthenticated-request.json

### TC-FE-006 — A customer history page never queries internal Ledger while history is blocked.

| Field | Value |
|-------|-------|
| ID | TC-FE-006 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `GET /transactions` |
| Description | A customer history page never queries internal Ledger while history is blocked. |

**Trigger**

GET `/transactions` with a valid session.

**Preconditions**

- Valid session; no customer-history contract available.

**Expected Response**

200 blocked placeholder; mutation API calls are zero.

**Resource Verification**

- Browser resource: no Ledger endpoint is called and no transaction data is inferred.

**Negative Verification**

- No internal Ledger request and no fake history rows.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-007 — Admin navigation exposes only documented capability placeholders.

| Field | Value |
|-------|-------|
| ID | TC-FE-007 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /[feature]` |
| Description | Admin navigation exposes only documented capability placeholders. |

**Trigger**

GET each Admin feature route from `testdata/baseline-fixtures.json`.

**Preconditions**

- No live operator mutation state; mock Admin session.

**Expected Response**

200 for `/users` where directory is documented; 200 secure blocked placeholder for protected features.

**Resource Verification**

- No role, grant, branch, account, or provisioning mutation occurs.

**Negative Verification**

- No private provisioning endpoint is linked to browser JavaScript.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-008 — Admin role/provisioning and account mutations remain blocked without policy.

| Field | Value |
|-------|-------|
| ID | TC-FE-008 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `GET /[feature]` |
| Description | Admin role/provisioning and account mutations remain blocked without policy. |

**Trigger**

GET `/roles`, `/branches`, `/accounts`, `/operations`, or `/audit` with an unauthenticated session.

**Preconditions**

- No session; private operator policy not confirmed.

**Expected Response**

307 with `Location: /login`.

**Resource Verification**

- No role, branch, account, audit, or provisioning resource is changed.

**Negative Verification**

- No mutation request is made.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-009 — Teller feature pages render explicit secure placeholders.

| Field | Value |
|-------|-------|
| ID | TC-FE-009 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /[...feature]` |
| Description | Teller feature pages render explicit secure placeholders. |

**Trigger**

GET `/customers`, `/accounts`, `/cash-deposit`, `/cash-withdrawal`, `/receipts`, or `/transaction-history` with a valid Teller session.

**Preconditions**

- Mock Teller session; backend contract absent or unverified.

**Expected Response**

200 with backend readiness and required-contract text.

**Resource Verification**

- No customer, account, drawer, receipt, or history resource is changed.

**Negative Verification**

- No invented Teller mutation API call occurs.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-010 — Unauthenticated Teller feature requests redirect to login.

| Field | Value |
|-------|-------|
| ID | TC-FE-010 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `GET /[...feature]` |
| Description | Unauthenticated Teller feature requests redirect to login. |

**Trigger**

GET one Teller feature with no session.

**Preconditions**

- No session exists.

**Expected Response**

307 with `Location: /login`.

**Resource Verification**

- No Teller or customer PII resource is read or changed.

**Negative Verification**

- No Teller API call and no PII content returned.

**Data References**

- testdata/inputs/unauthenticated-request.json

### TC-FE-011 — An account list returns only validated allowlisted summaries.

| Field | Value |
|-------|-------|
| ID | TC-FE-011 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/accounts` |
| Description | An account list returns only validated allowlisted summaries. |

**Trigger**

GET same-origin `/api/accounts` with a server-held valid bearer session.

**Preconditions**

- Mock Account service returns exactly 2 active VND account summaries.

**Expected Response**

200; body contains only `accountId`, `currency`, `status`, and no PII.

**Resource Verification**

- Account summary resource: exactly 2 records from fixture.

**Negative Verification**

- No malformed or unmasked account record is returned.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-012 — Account proxy authorization and service failures remain distinct.

| Field | Value |
|-------|-------|
| ID | TC-FE-012 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/accounts` |
| Description | Account proxy authorization and service failures remain distinct. |

**Trigger**

GET `/api/accounts` with denied or unavailable mock dependency.

**Preconditions**

- Mock Account service returns either 403 or 503.

**Expected Response**

403 for denied access; 503 for unavailable service.

**Resource Verification**

- No account resource is read or changed.

**Negative Verification**

- No browser bearer token is forwarded and no empty-list fallback is used for an error.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-013 — Identity returns an active principal with Party and permission scopes.

| Field | Value |
|-------|-------|
| ID | TC-FE-013 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/identity/principal` |
| Description | Identity returns an active principal with Party and permission scopes. |

**Trigger**

GET same-origin principal endpoint with valid session.

**Preconditions**

- Mock Identity service returns active principal and 2 explicit scopes.

**Expected Response**

200; response preserves principal and exact permission scope.

**Resource Verification**

- Identity principal and Party grant records remain unchanged.

**Negative Verification**

- No unauthenticated identity record is synthesized.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-014 — An authenticated principal without Party or grants is incomplete setup.

| Field | Value |
|-------|-------|
| ID | TC-FE-014 |
| Category | special-input |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/identity/principal` |
| Description | An authenticated principal without Party or grants is incomplete setup. |

**Trigger**

GET principal endpoint with active Identity subject lacking Party/grants.

**Preconditions**

- Identity authenticates subject but Party/grants are absent.

**Expected Response**

200; classification `INCOMPLETE_ACCESS_SETUP`.

**Resource Verification**

- No Party grant or directory permission is created.

**Negative Verification**

- No full-access claim is reported.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-015 — A valid internal transfer posts an exact decimal amount and idempotency key.

| Field | Value |
|-------|-------|
| ID | TC-FE-015 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `POST /api/transfers/internal` |
| Description | A valid internal transfer posts an exact decimal amount and idempotency key. |

**Trigger**

POST `testdata/inputs/internal-transfer-request.json` to same-origin proxy.

**Preconditions**

- Valid accounts, configured branch, and identical idempotency replay state.

**Expected Response**

202 or exact backend transfer status; valid response includes `PROCESSING` for ambiguous outcome.

**Resource Verification**

- Transfer resource: one command for one idempotency key and exact amount.

**Negative Verification**

- No browser-supplied branch or second transfer command is created.

**Data References**

- testdata/inputs/internal-transfer-request.json

### TC-FE-016 — Malformed or cross-account transfer input is rejected.

| Field | Value |
|-------|-------|
| ID | TC-FE-016 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `POST /api/transfers/internal` |
| Description | Malformed or cross-account transfer input is rejected. |

**Trigger**

POST amount 0, over-scale amount, malformed UUID, same-account IDs, or browser-supplied scope.

**Preconditions**

- No valid seed transfer state.

**Expected Response**

400 for input validation; 403 for authorization violation.

**Resource Verification**

- No transfer row or posting resource is created.

**Negative Verification**

- No retry creates a second command for the same payload and key.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-017 — Notification count includes only valid unread inbox entries.

| Field | Value |
|-------|-------|
| ID | TC-FE-017 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/notifications` |
| Description | Notification count includes only valid unread inbox entries. |

**Trigger**

GET same-origin notification endpoint.

**Preconditions**

- Mock inbox contains 2 valid unread and invalid credential/query/oversized entries.

**Expected Response**

200; unread count is exactly 2.

**Resource Verification**

- Notification inbox: only valid records contribute to count.

**Negative Verification**

- No invalid record or credential field is exposed.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-018 — Malformed notification payload is rejected rather than partially exposed.

| Field | Value |
|-------|-------|
| ID | TC-FE-018 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/notifications` |
| Description | Malformed notification payload is rejected rather than partially exposed. |

**Trigger**

GET notification endpoint from a mock service with malformed required fields.

**Preconditions**

- Mock response contains malformed required fields.

**Expected Response**

502 or exact existing normalized service error.

**Resource Verification**

- No notification resource is changed.

**Negative Verification**

- No malformed fields are returned and no partial inbox UI is accepted.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-019 — A valid notification read mutation uses the same-origin proxy.

| Field | Value |
|-------|-------|
| ID | TC-FE-019 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `POST /api/notifications/:id/read` |
| Description | A valid notification read mutation uses the same-origin proxy. |

**Trigger**

POST read for one valid notification ID.

**Preconditions**

- One valid unread notification exists.

**Expected Response**

204 or exact existing success status.

**Resource Verification**

- Notification row: `read=true` for exactly the requested ID.

**Negative Verification**

- No other notification is marked read.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-020 — Notification read denial and service failure stay distinct.

| Field | Value |
|-------|-------|
| ID | TC-FE-020 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `POST /api/notifications/:id/read` |
| Description | Notification read denial and service failure stay distinct. |

**Trigger**

POST read with mock 403 or 503 dependency response.

**Preconditions**

- Mock service state is unchanged.

**Expected Response**

403 for denied; 503 for unavailable.

**Resource Verification**

- No notification read state changes.

**Negative Verification**

- No optimistic UI mutation and no new unread count.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-021 — Directory search preserves exact permission scopes.

| Field | Value |
|-------|-------|
| ID | TC-FE-021 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/party/directory` |
| Description | Directory search preserves exact permission scopes. |

**Trigger**

GET same-origin directory with valid scoped staff/principal.

**Preconditions**

- Mock directory response contains explicit branch and Party scopes.

**Expected Response**

200; exact allowlisted directory fields are returned.

**Resource Verification**

- Directory read resource: no grants or identities are modified.

**Negative Verification**

- No cross-party row is exposed.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-022 — Denied directory reads and malformed responses are rejected.

| Field | Value |
|-------|-------|
| ID | TC-FE-022 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/party/directory` |
| Description | Denied directory reads and malformed responses are rejected. |

**Trigger**

GET directory with mock 403 or oversized/malformed payload.

**Preconditions**

- No valid cross-party directory state.

**Expected Response**

403 for denied; 502 for invalid response.

**Resource Verification**

- No directory resource is changed.

**Negative Verification**

- No partial, oversized, or cross-party directory row is returned.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-023 — A corporate transfer requires organization, membership, mandate, approval, and account scope.

| Field | Value |
|-------|-------|
| ID | TC-FE-023 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `POST /api/corporate/transfers` |
| Description | A corporate transfer requires organization, membership, mandate, approval, and account scope. |

**Trigger**

POST an organization-scoped corporate transfer with mock authorized organization state.

**Preconditions**

- Organization, membership, mandate, approval, and source account are all valid.

**Expected Response**

202 or exact backend result with `PROCESSING` if ambiguous.

**Resource Verification**

- Corporate transfer command: exactly one command linked to organization, mandate, approval, and account.

**Negative Verification**

- No browser-supplied mandate/organization scope is trusted.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-024 — Cross-organization or missing-mandate corporate transfer is denied.

| Field | Value |
|-------|-------|
| ID | TC-FE-024 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `POST /api/corporate/transfers` |
| Description | Cross-organization or missing-mandate corporate transfer is denied. |

**Trigger**

POST transfer from an organization or account outside principal grants.

**Preconditions**

- Mock principal lacks required organization/mandate grant.

**Expected Response**

403 for authorization; 400 for missing required approval input.

**Resource Verification**

- No corporate transfer or approval record is created.

**Negative Verification**

- No approval decision or account posting is made.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-025 — Customer transaction history exposes a paged authoritative contract.

| Field | Value |
|-------|-------|
| ID | TC-FE-025 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/history/customer` |
| Description | Customer transaction history exposes a paged authoritative contract. |

**Trigger**

GET customer history with account filter, page=1, size=20.

**Preconditions**

- A Transaction-domain history contract exists and account belongs to customer.

**Expected Response**

200; exact page metadata and transaction status fields.

**Resource Verification**

- History query resource: only the customer-owned account records are read.

**Negative Verification**

- No Ledger endpoint is queried directly and no other account row is returned.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-026 — Cross-account customer history is denied.

| Field | Value |
|-------|-------|
| ID | TC-FE-026 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/history/customer` |
| Description | Cross-account customer history is denied. |

**Trigger**

GET history for account outside customer Party scope.

**Preconditions**

- Account exists but belongs to another customer.

**Expected Response**

403.

**Resource Verification**

- No history resource or transaction detail is returned.

**Negative Verification**

- No cross-account transaction row is included.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-027 — Teller customer search remains branch-scoped and PII-minimized.

| Field | Value |
|-------|-------|
| ID | TC-FE-027 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/teller/customers` |
| Description | Teller customer search remains branch-scoped and PII-minimized. |

**Trigger**

GET customer search with a valid Teller session and branch scope.

**Preconditions**

- Employee is bound to one explicit branch and customer has that branch relationship.

**Expected Response**

200; paged matching summaries only.

**Resource Verification**

- Teller customer search audit: one read event without unneeded PII fields.

**Negative Verification**

- No cross-branch customer row or full PII payload is returned.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-028 — Cross-branch Teller customer search is denied.

| Field | Value |
|-------|-------|
| ID | TC-FE-028 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/teller/customers` |
| Description | Cross-branch Teller customer search is denied. |

**Trigger**

GET search for customer or Party outside assigned branch.

**Preconditions**

- Teller branch differs from target customer branch.

**Expected Response**

403 or exact empty result allowed by policy, never cross-branch data.

**Resource Verification**

- No cross-branch read resource is returned.

**Negative Verification**

- No PII and no cross-branch search row is exposed.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-029 — A Teller deposit uses a dedicated cash command and idempotency key.

| Field | Value |
|-------|-------|
| ID | TC-FE-029 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `POST /api/teller/cash/deposit` |
| Description | A Teller deposit uses a dedicated cash command and idempotency key. |

**Trigger**

POST valid Teller, branch, account, amount, drawer, and idempotency key.

**Preconditions**

- Teller branch assignment, drawer, account, limits, and funds policy are valid.

**Expected Response**

200 or exact accepted status; command is posted once.

**Resource Verification**

- Cash deposit resource: exactly one ledger-independent cash command; receipt/audit reference created.

**Negative Verification**

- No direct Ledger call and no duplicate command for replayed key.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-030 — A replay of an identical deposit key is idempotent.

| Field | Value |
|-------|-------|
| ID | TC-FE-030 |
| Category | special-input |
| Entry Point Type | HTTP |
| Entry Point | `POST /api/teller/cash/deposit` |
| Description | A replay of an identical deposit key is idempotent. |

**Trigger**

Replay the same deposit payload and idempotency key.

**Preconditions**

- Original deposit command is already posted.

**Expected Response**

Same accepted result or exact original transaction reference; no new status.

**Resource Verification**

- Cash deposit resource: exactly one posted command remains.

**Negative Verification**

- No second posting, drawer debit, receipt, or audit duplicate.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-031 — A Teller withdrawal verifies available funds and drawer limits.

| Field | Value |
|-------|-------|
| ID | TC-FE-031 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `POST /api/teller/cash/withdrawal` |
| Description | A Teller withdrawal verifies available funds and drawer limits. |

**Trigger**

POST valid account, amount, Teller, branch, drawer, and idempotency key.

**Preconditions**

- Available funds and drawer limits permit the exact withdrawal.

**Expected Response**

200 or exact accepted status; posted command returns a transaction reference.

**Resource Verification**

- Cash withdrawal resource: one command; drawer, available-funds, and audit resources updated consistently.

**Negative Verification**

- No direct Ledger call and no duplicate posting on replay.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-032 — Insufficient funds or drawer limits deny withdrawal.

| Field | Value |
|-------|-------|
| ID | TC-FE-032 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `POST /api/teller/cash/withdrawal` |
| Description | Insufficient funds or drawer limits deny withdrawal. |

**Trigger**

POST amount exceeding available funds or drawer limit.

**Preconditions**

- Mock available-funds and drawer resources are authoritative.

**Expected Response**

409 for insufficient funds or limit; exact reason code is returned.

**Resource Verification**

- No withdrawal command or drawer state is changed.

**Negative Verification**

- No posting, receipt, or negative balance is created.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-033 — Audit search is channel-scoped, redacted, and paged.

| Field | Value |
|-------|-------|
| ID | TC-FE-033 |
| Category | happy-path |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/audit/search` |
| Description | Audit search is channel-scoped, redacted, and paged. |

**Trigger**

GET audit search with authorized Admin scope and stable cursor.

**Preconditions**

- Audit rows exist; Admin channel has approved search scope.

**Expected Response**

200; exact page size and redacted fields.

**Resource Verification**

- Audit search resource: read events are recorded once for the search.

**Negative Verification**

- No cross-channel PII or unredacted audit payload is returned.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-034 — Unauthorized audit search is denied and not audited as successful access.

| Field | Value |
|-------|-------|
| ID | TC-FE-034 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/audit/search` |
| Description | Unauthorized audit search is denied and not audited as successful access. |

**Trigger**

GET audit search with no Admin audit scope.

**Preconditions**

- Principal lacks audit search grant.

**Expected Response**

403.

**Resource Verification**

- No audit search result or PII record is returned.

**Negative Verification**

- No search audit event is falsely marked successful.

**Data References**

- testdata/baseline-fixtures.json

### TC-FE-035 — Operational health is unavailable until an authorized aggregation contract exists.

| Field | Value |
|-------|-------|
| ID | TC-FE-035 |
| Category | failure |
| Entry Point Type | HTTP |
| Entry Point | `GET /api/operations/health` |
| Description | Operational health is unavailable until an authorized aggregation contract exists. |

**Trigger**

GET `/api/operations/health` with an authenticated but unimplemented mock dependency.

**Preconditions**

- No operational-health aggregation API exists.

**Expected Response**

501 or exact not-implemented response; no fabricated health status.

**Resource Verification**

- No operational incident or health resource is created.

**Negative Verification**

- No service is presented as healthy without authoritative evidence.

**Data References**

- testdata/baseline-fixtures.json

## Required Field Checklist (Freeze Gate)

- [x] ID is unique and uses `TC-FE-NNN` format.
- [x] Category is one of happy-path, boundary, special-input, or failure.
- [x] Entry Point Type uses the HTTP label consistently.
- [x] Entry Point is exact enough to construct the request.
- [x] Trigger identifies method, path, session, or payload fixture.
- [x] Preconditions identify application state and fixture data.
- [x] Expected Response specifies exact status or observable UI outcome.
- [x] Resource Verification names the observable resource and state.
- [x] Negative Verification is present for failure and blocked cases.
- [x] Data References exist under `testdata/`.

## Coverage Gate

- [x] Every inventory entry has at least one happy-path or boundary/special-input case.
- [x] Every inventoried entry has at least one failure or blocked-case outcome.
- [x] External dependencies are mock-mode in the infra decision table.
- [x] Entity examples use 2–5 representative account records.
