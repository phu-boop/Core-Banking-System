# API Contracts

**Status:** design contract; unimplemented items remain **PROPOSED**. **Source review:** 2027-01-03; live runtime is UNVERIFIED. First slices of Party, Branch, and Corporate have corresponding business APIs in the repository; Identity, Membership, Mandate, approval, and other domains remain design. REST is accepted for synchronous service-to-service calls in the first implementation slice by [ADR-012](../../decisions/ADR-012-phase-2-identity-party-corporate-branch.md); API Gateway technology remains OPEN. Keycloak/OIDC is the initial Identity Provider. Request/response examples are schematic; enum values, limits, routes and detailed field rules require domain review.

## Conventions

- JSON over HTTPS is **PROPOSED**. IDs are opaque. Timestamps use RFC-3339 UTC.
- Monetary amounts are decimal strings, e.g. `"1250.00"`; currency in MVP is `"VND"`. Java must use `BigDecimal`; never parse as floating point.
- Error format: RFC 9457 `application/problem+json` with `type`, `status`, `title`, optional `detail`/`instance`, plus local extensions `code`, `correlationId`, `traceId`, `retryable`, `details` (see [Error Handling Contract](./ERROR-HANDLING-CONTRACT.md)):

```json
{
  "type": "https://problems.core-banking.internal/v1/account/account-not-eligible",
  "title": "Account Not Eligible",
  "status": 422,
  "detail": "The account is not eligible for this operation.",
  "instance": "/v1/transfers/internal",
  "code": "ACCOUNT.ACCOUNT_NOT_ELIGIBLE",
  "correlationId": "request-id",
  "traceId": "trace-id",
  "retryable": false
}
```

- Compatibility bridge (PROPOSED for legacy clients): the earlier 4-field envelope `{ "code", "message", "correlationId", "details" }` maps `code`→`code`, `message`→`detail`, `correlationId`→`correlationId`, `details`→`details`. Gateway/BFF must not swallow or rewrite domain `type`/`code`/`status`; see [Error Handling Contract](./ERROR-HANDLING-CONTRACT.md).
- Common HTTP errors: `400` invalid input, `401` unauthenticated, `403` unauthorized, `404` resource absent/not visible, `409` state or idempotency conflict, `422` business validation failure, `429` rate limit, `503` dependency unavailable / unknown outcome requiring reconciliation, `500` unexpected technical failure. `timeout` / `UNRESOLVED` financial outcomes are never reported as definitive failure without verified outcome.
- Each service enforces authorization for its own resource and business operation. API Gateway must not be the only authorization layer.
- For an API that uses idempotency, scope it by actor, operation and business scope; default retention is 24 hours. Same key/same payload replays the prior result; same key/different payload returns `409 Conflict`. Each command must state if idempotency applies and define its business scope; key format/storage are not prescribed. See [ADR-012](../../decisions/ADR-012-phase-2-identity-party-corporate-branch.md).
- Channel context is explicit in Phase 7 as `INTERNET_BANKING`, `ADMIN` or `TELLER`. Channel is not an authorization grant and must not replace account, organization, branch or resource scope.

## Authentication — Identity & Access

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `GET /v1/identity/me` | none → validated internal principal (`userId`, optional `partyId`, approved context) | Validate Keycloak OIDC token and resolve active `(issuer, subject)` mapping | Authenticated principal; only trusted grants/context returned | invalid/expired token, inactive identity, forbidden | Not applicable |
| `GET /v1/identity/users` | optional exact `userId`, bounded `offset`/`limit` → paginated mappings and Role Assignment summaries | Active operator mapping; exact user UUID; bounded pagination; results must match an active Identity operator-to-Party allowlist entry | `identity-service` audience, `core-banking-web:user-directory-reader` client role, active Identity mapping, and explicit Party allowlist; Party scope is never caller-selected | invalid token, missing role/scope, invalid pagination, unavailable Identity | Not applicable |
| `POST /internal/v1/principals:resolve` | validated issuer/subject pair supplied by Corporate → canonical `userId`, active status | Issuer/subject pair, active Identity mapping | Service audience `identity-service` plus client role `identity-principal-resolver` | invalid principal, inactive mapping, forbidden, unavailable Identity | Not applicable |
| `GET /internal/v1/principals/{userId}` | internal canonical user ID → active status and canonical `userId` | Target is a UUID; principal exists and is active | Private approved caller with audience `identity-service` and the corresponding private client role | not found, inactive principal, forbidden | Not applicable |
| `POST /internal/v1/provisioning/dry-runs` **(PROPOSED)** | immutable action preview → resolved target and validation/approval requirements | Exact target, action, scope, ticket and reason | Keycloak client role `operator`; no mutation | invalid action, forbidden, owner dependency unavailable | No mutation; dry-run must not persist an approved request |
| `POST /internal/v1/provisioning/requests` **(PROPOSED)** | immutable action request + idempotency key → request ID/status/payload hash | Required reason/ticket; canonical payload | Keycloak client role `operator` | invalid payload, forbidden, conflict | Actor + operation + canonical payload hash |
| `GET /internal/v1/provisioning/requests/{requestId}` **(PROPOSED)** | request ID → immutable request, approval and application state | Request belongs to authorized operator/approver view | `operator` or `approver`; no unscoped search | not found, forbidden | Not applicable |
| `POST /internal/v1/provisioning/requests/{requestId}/approve` **(PROPOSED)** | payload hash/approval note → approved status | Request pending; approver differs from requester; hash matches | Keycloak client role `approver` | not pending, same actor, hash mismatch, forbidden | Approval is uniquely bound to request and payload hash |
| `POST /internal/v1/provisioning/requests/{requestId}/apply` **(PROPOSED)** | approved request ID + request hash → completed or partial result | Revalidate target, Role Version, permissions, scope, Party/owner references, approver separation | Keycloak client role `operator` | unavailable owner/audit, invalid state, forbidden, partial external operation | Request ID + canonical payload hash |
| `POST /internal/v1/retail-seeds/prepare` **(implemented, local-only)** | reason + ticket + `Idempotency-Key` → run, Party/User/Account IDs, pending Role Assignment request/hash | Fixed `DEMO-CUST-001`; active operator; only loopback services and `core-banking` realm | Keycloak client role `operator`; owner calls use dedicated service clients | changed idempotency payload (`409`), invalid owner or mapping (`409`/`422`), unavailable dependency (`503`); partial stages are persisted | Actor + key + immutable payload hash; each owner step uses stable run-scoped keys |
| `GET /internal/v1/retail-seeds/{runId}` **(implemented, local-only)** | run ID → stage status and safe error code | Active Identity mapping and known run | `operator` or `approver`; no unscoped search | not found, forbidden | Not applicable |
| `POST /internal/v1/retail-seeds/{runId}/complete` **(implemented, local-only)** | run ID → `COMPLETED` after verification | Active Party, fixed Account, Identity mapping, completed active `RETAIL_CUSTOMER` v1 `SELF` assignment; keep `UPDATE_PASSWORD` required | Keycloak client role `operator` | incomplete approval/records (`409`), unavailable dependency (`503`) | Same run may be safely retried; no automatic cleanup |
| `POST /internal/v1/retail-seeds/{runId}/secondary-account` **(implemented, local transfer-test only)** | completed run ID → fixed Account `DEMO-ACC-CUST-002` (`PAYMENT`/`VND`) | Run must be `COMPLETED`; provisioner revalidates the original Party, primary Account and active Retail assignment; Account Service validates active Individual Party | Active mapped `operator`; owner call uses dedicated Account seed client role | incomplete seed (`409`), owner mismatch (`409`), unavailable owner (`503`), forbidden (`403`) | Stable run-scoped owner idempotency key; no caller-supplied Party/account number; no automatic cleanup |

Keycloak owns login and token issuance. Use Authorization Code + PKCE for interactive user applications and Client Credentials for machine identities. Identity & Access must not expose a custom token-issuance endpoint or trust client-submitted permissions, organization or branch context. Resource services must enforce their own resource authorization. For the accepted initial user-authz slice, see [ADR-013](../../decisions/ADR-013-identity-authoritative-user-authorization.md): the service validates its own audience and resolves the caller through this endpoint using a token that also has the `identity-service` audience. The first implemented permission is `account:read` with `scopeType=SELF` and `scopeId` equal to the mapped Party UUID; Account Service additionally compares that Party UUID with the account owner. Other permission scopes and the controlled grant-provisioning process remain open.

## Customer — Party / Customer

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `POST /v1/customers` | `partyType`, approved type-specific profile → `partyId`, status | Required fields depend on approved customer rules; duplicate candidates use soft matching and human review; no default National ID/phone/email uniqueness | Customer-creation permission for channel/actor; staff scope where relevant | invalid profile, duplicate candidate requiring review, forbidden scope, unavailable verification | If enabled, actor + operation + customer business scope; 24-hour default; exact scope and key storage are per-operation decisions |
| `GET /v1/customers/{partyId}` | none → customer profile and status | Valid ID | Current Identity principal must map to `partyId` and have `party:read SELF` for that ID | not found/not visible, forbidden, Identity unavailable | Not applicable |
| `GET /internal/v1/parties/{partyId}/reference` | none → `partyId`, `partyType`, `status` | Valid Party ID | Service audience `party-service` plus client role `party-reference-reader`; no broad customer profile permission | not found, forbidden, unavailable Party owner | Not applicable |
| `PATCH /v1/customers/{partyId}` | allowed profile fields + version → updated profile/version | Only mutable fields; concurrency/version check; one primary managing branch at a time, reassignment is audited | Current Identity principal must map to `partyId` and have `party:update SELF` for that ID | invalid field, stale version, forbidden, not found, Identity unavailable | Optimistic version prevents lost update; if command idempotency is used, apply the ADR-012 scope/retention rule |

## Corporate

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `POST /v1/organizations` | `partyId` → `organizationId`, status | Party must be type `ORGANIZATION`; exactly one logical Party reference per Organization and one-to-one mapping; legal profile fields TBD | Corporate onboarding permission | invalid/missing Party, wrong Party type, duplicate organization, forbidden | If enabled, actor + operation + organization business scope; 24-hour default; exact scope and key storage are per-operation decisions |
| `POST /v1/organizations/{organizationId}/members` **(implemented)** | `userId`, `roleCode` → `membershipId`, status | Organization exists; canonical `userId` is active in Identity; role code is valid | Organization-scoped `membership:manage` or `approval-policy:manage` | invalid/inactive Identity principal (`422`), duplicate active membership (`409`), organization absent (`404`), forbidden (`403`) | Not implemented |
| `GET /v1/organizations/{organizationId}/members` **(implemented)** | none → Membership list | Organization exists | Organization-scoped `membership:manage` or `approval-policy:manage` | organization absent (`404`), forbidden (`403`) | Not applicable |
| `POST /v1/organizations/{organizationId}/members/{membershipId}/mandates` **(implemented)** | `mandateScope` → `mandateId`, status | Membership belongs to organization and is active | Organization-scoped `membership:manage` or `approval-policy:manage` | invalid data (`422`), duplicate active mandate (`409`), membership absent (`404`), forbidden (`403`) | Not implemented |
| `GET /v1/organizations/{organizationId}` | none → organization profile and status | Valid ID | Organization-level authorization | not found/not visible, forbidden | Not applicable |

The Corporate Organization first slice implements `partyId` and `ACTIVE` status. Corporate also implements policy, Membership, Mandate, approval request/decision and history persistence. Corporate validates the logical Party reference by calling Party's owner API with a Keycloak Client Credentials token. The service client must be configured for the Party API audience and `party:read`; exact Keycloak client/claim mapping remains OPEN.

Party profile read/update tokens must also be accepted by Identity's `/v1/identity/me` endpoint. Party evaluates current Identity grants on each request; JWT Party grant claims alone do not authorize either operation. The implemented policy is self-only (`SELF` mapped to the Identity principal's Party ID); staff cross-Party access is not enabled.

## Branch

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `POST /v1/branches` | `code`, `name`, optional approved metadata → `branchId`, status | Unique code; required fields | Branch administration permission | duplicate code, invalid data, forbidden | Key recommended |
| `GET /v1/branches/{branchId}` | none → branch metadata/status | Valid ID | Branch visibility scope | not found/not visible, forbidden | Not applicable |
| `GET /v1/branches` | optional `status`, `page` (default `0`), `size` (default `20`) → branch page | `page >= 0`; `1 <= size <= 100`; status is `ACTIVE` or `INACTIVE` | Branch-scoped permission; list includes only branches visible to the caller unless caller has global branch-read permission | invalid filter/page, forbidden | Not applicable |

The Branch first slice uppercases trimmed codes, trims names, and treats codes as case-insensitively unique. Its current `branch_permissions` / `branch_grants` JWT claim mapping is provisional; the canonical permission catalog and Identity/Keycloak claim mapping remain OPEN. Branch status transitions are not implemented in this slice.

## Account

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `POST /v1/accounts` | `partyId`, caller-supplied `accountNumber` → `accountId`, status; runtime fixes `accountType=PAYMENT`, `currency=VND` | Account number matches the supported format; Party owner API confirms an `ACTIVE INDIVIDUAL` Party | Existing `account:create` authority; the Retail customer's `account:read SELF` does not permit account creation | invalid number, missing/inactive/non-individual Party (`422`), duplicate number or idempotency conflict (`409`), Party owner unavailable (`503`), forbidden (`403`) | Required `Idempotency-Key`; same actor/key/payload replays the original response, changed payload returns `409` |
| `POST /internal/v1/accounts/retail-seeds` **(new)** | Fixed `seedCode=DEMO-CUST-001` + `partyId` → `accountId`, status | Only the approved local Retail seed; Account Service independently validates the owner Party and fixes `DEMO-ACC-CUST-001`, `PAYMENT`, `VND` | Dedicated `account-retail-seed-create` service-client role; never the customer's token | wrong seed code or ineligible Party (`422`), idempotency conflict/in progress (`409`), Party owner unavailable (`503`), missing service role (`403`) | Required `Idempotency-Key`; durable replay and payload-conflict detection |
| `GET /v1/accounts/{accountId}` | none → account metadata/status (no authoritative balance) | Valid ID | Account ownership/org/branch/channel scope | not found/not visible, forbidden | Not applicable |
| `POST /v1/accounts/{accountId}/blocks` | `reasonCode`, `requestId` → account status/version | Valid transition and reason per approved policy | Account-block permission; branch/org scope checked | invalid transition, not found, forbidden, concurrency conflict | Required for retryable command; actor + operation + business scope, 24-hour default; exact scope to define |

No endpoint may directly change an authoritative balance; financial posting belongs to Ledger.

## Transfer

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `POST /v1/transfers` | `sourceAccountId`, destination type/reference, `amount`, `currency=VND`, `channel`, optional requested processing branch → `transferId`, `transactionId`, status, correlation ID | Positive amount; VND only; account eligibility; internal/interbank route; limits/business-day rules remain OPEN | Account/org/channel/branch scope; Corporate policy/Maker–Checker when applicable | malformed/unsupported currency, ineligible account, approval required, duplicate key with different payload, conflict; external outcome may be unknown | Required; actor + operation + business scope, 24-hour default; exact scope to define |
| `POST /v1/transfers/internal` | Retail internal transfer request → transfer/transaction status and optional Ledger journal reference | Source/destination distinct; VND; caller and both accounts pass Party/account/branch scope; source balance is checked atomically by Ledger when sufficiency enforcement is enabled | Retail channel, account grants and active Identity Party; same-Party account preflight | unowned account, blocked/closed account, insufficient funds, invalid amount/currency, duplicate key conflict | Required; actor + operation + branch business scope |
| `POST /v1/transfers/internal/{transferId}/reconcile` | none → current retail transfer status | Processing transfer only; operation-key lookup is verified against Ledger | Transfer read scope | ledger lookup unavailable/not found remains unresolved; settled only when Ledger journal is POSTED | Not applicable |
| `GET /v1/transfers/{transferId}` | none → transfer/transaction status, timestamps, references | Valid ID | Source/destination account or organization/branch visibility scope | not found/not visible, forbidden | Not applicable |
| `POST /v1/transfers/{transferId}/cancel-requests` | `reason` → cancellation request/status | Only if cancellation transition is permitted; cancellation rules OPEN | Same transaction scope plus cancel permission | already settled, unsupported transition, forbidden, outcome unknown | Required for command retries; scope OPEN |

Timeouts must not be returned as definitive failure without verified outcome; expose an unresolved/processing state.

The customer frontend uses same-origin Next.js proxy routes for retail internal submit/read/reconcile. The proxy keeps the access token server-side and supplies the configured processing branch; browser-supplied branch scope is not trusted. The existing retail Transfer response may return `FAILED` without a specific failure reason when Ledger rejects posting, so the UI must not invent an insufficient-funds explanation unless the API returns the explicit `422` contract.

## Ledger

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `POST /internal/ledger/journals` | `transactionId`, `currency`, `entries[{accountId, side, amount}]` → `journalId`, `POSTED`, `postedAt` | Positive amounts; supported VND; at least required entries; total Debit = total Credit; references validated; balanced posting | `ledger-journal-writer` service role; Ledger enforces posting policy | unbalanced journal, invalid entry, account/reference failure, duplicate request, concurrency conflict | Required; unique operation key, replay returns same result |
| `POST /internal/ledger/journals` with `enforceSufficientFunds=true` | Retail journal request → posted journal or insufficient-funds 422 | Atomic debit balance check under account lock; no overdraft in the MVP | Internal Ledger posting operation | insufficient funds returns 422 and rolls back journal header/entries/audit | Required operation key replay |
| `GET /internal/ledger/operations/{operationKey}` | operation key → journal ID/status | Exact operation-key lookup | `ledger-journal-reader` service role | 404 for no journal | Not applicable |
| `POST /internal/ledger/journals/{journalId}/reversals` | `reasonCode`, `transactionId` → reversal journal reference/status | Original journal posted and not already reversed per policy; balanced reverse entries | `ledger-journal-reverser` service role; reason/actor audited | not found, already reversed, invalid state, forbidden | Required; one effective reversal per authorized reversal command |
| `GET /internal/ledger/journals/{journalId}` | none → journal header and entries | Valid ID | `ledger-journal-reader` service role | not found, forbidden | Not applicable |
| `GET /internal/ledger/accounts/{accountId}/balance` | optional `asOf` → `accountId`, `currency`, `balance`, `asOf` | Valid account reference; VND only; consistency/as-of semantics must be defined | `ledger-balance-reader` service role; Account enforces customer/account scope before forwarding the result | account unknown, forbidden, projection lag/unavailable | Not applicable; read only |

Posting must be atomic inside Ledger. Posted entries are immutable; no update/delete API is proposed.

All Ledger endpoints require a signed bearer token with the configured Keycloak issuer and `ledger-service` audience. Client roles are enforced per operation: `ledger-journal-writer` for journal posting, `ledger-journal-reverser` for reversal, `ledger-journal-reader` for journal and operation lookup, and `ledger-balance-reader` for balance reads. Account obtains a Client Credentials token for balance reads; Transfer obtains one for journal posting and reconciliation lookup. The `/internal` path and private service networking are not authorization controls.

## Payment

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `POST /internal/payments` | `transferId`, destination reference, `amount`, `currency=VND`, `correlationId` → `paymentId`, submission status | Transfer is eligible for external submission; external fields per provider contract (OPEN) | Transfer service identity; Payment validates caller and operation | invalid request, provider rejection, unavailable provider, timeout/outcome unknown | Required; dedupe by business operation/provider submission scope |
| `GET /internal/payments/{paymentId}` | none → status, external reference if present, timestamps | Valid ID | Authorized internal caller and transfer scope | not found, forbidden, unresolved external outcome | Not applicable |
| `POST /internal/payments/{paymentId}/outcomes` | `outcome`, `outcomeSource`, optional `providerReference`, `correlationId` → payment status and provider reference | Outcome must be `UNRESOLVED`, `SETTLED`, or `FAILED`; settled/failed requires verified outcome source | Authorized reconciliation/provider callback service identity | stale/terminal conflict, invalid outcome, duplicate replay | Outcome is deduplicated by payment, outcome, source and provider reference |

Provider/protocol-specific routes, callbacks and reconciliation API are intentionally unspecified. REST is the synchronous internal API default for the first implementation slice; event transport remains OPEN.
The provider-neutral Payment statuses are `PENDING_SUBMISSION`, `UNRESOLVED`, `SETTLED`, and `FAILED`. A timeout or unavailable provider response MUST remain `UNRESOLVED`; it is not a definitive failure.

## Approval — Corporate core

The Corporate Approval core accepts an opaque operation type/reference from the owning service and does not execute the operation. Policy writes require an organization-scoped `approval-policy:manage` grant represented by the existing provisional `corporate_grants` convention (`permission`, `scopeType: "ORGANIZATION"`, `scopeId`). Checker decisions require an active Membership and Mandate matching the current level's role/mandate scope. Canonical Keycloak claim mapping and the owner-service request permission remain subject to Identity integration review. Policy administration endpoints below are implemented; approval request, decision and history-read endpoints remain proposed.

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `GET /v1/organizations/{organizationId}/approval-policies` **(implemented)** | optional `operationType` → policy/version list | Organization exists; operation type is an opaque non-whitespace value of 1–64 characters | Organization-scoped `approval-policy:manage` grant | organization not found, invalid filter, forbidden | Not applicable |
| `POST /v1/organizations/{organizationId}/approval-policies` **(implemented)** | `operationType`, ordered `levels[]` → `policyId`, `version`, `status=DRAFT` | Operation type is opaque and 1–64 characters; at least one level with a valid role code and mandate scope; one active version per organization/operation type | Organization-scoped `approval-policy:manage` grant | invalid policy (`422`), forbidden (`403`), conflict (`409`), organization not found (`404`) | Not implemented |
| `POST /v1/organizations/{organizationId}/approval-policies/{policyId}/activate` **(implemented)** | none → policy/version/status | Draft or inactive policy belongs to organization; activation replaces prior active version for that operation type; active policy version fields and levels are immutable | Organization-scoped `approval-policy:manage` grant | not found (`404`), invalid lifecycle transition (`409`), forbidden (`403`) | Repeated activation of the active version is idempotent |
| `POST /v1/organizations/{organizationId}/approval-requests` **(implemented; owner principal mapping provisional)** | owner-supplied `operationType`, `operationReference` → `approvalId`, pinned `policyVersion`, status | Active policy exists for operation type; operation type and opaque reference are required | Organization-scoped `approval-request:submit` or `approval-policy:manage` | no active policy (`409`), invalid request (`422`), forbidden (`403`) | Not implemented for submission |
| `GET /v1/organizations/{organizationId}/approval-requests/{approvalId}` **(implemented)** | none → request status, pinned policy version and current step | Request belongs to organization | Organization read/submit/policy-management scope | not found (`404`), forbidden (`403`) | Not applicable |
| `POST /v1/organizations/{organizationId}/approval-requests/{approvalId}/decisions` **(implemented)** | `decision`, optional `reason`, optional body `idempotencyKey` → status, current level, history reference | Request pending; current level only; policy version is pinned; rejection is terminal | Maker–Checker enforced; Corporate queries an active Membership and active Mandate matching organization, exact subject, level role and mandate scope | not found (`404`), ineligible/self-approval (`403`), terminal/conflicting replay (`409`), missing key/invalid decision (`422`) | Required: `Idempotency-Key` header or body key; 24-hour same-key/same-payload replay; conflicting payload `409` |
| `GET /v1/organizations/{organizationId}/approval-requests/{approvalId}/history` **(implemented)** | none → append-only decision history | Request belongs to organization | Organization read or policy-management scope | not found (`404`), forbidden (`403`) | Not applicable |

Implemented policy creation and activation are audited in `organization_audit` in the same transaction. The database runtime role cannot update policy version fields or policy-level rows; it can only change a policy's lifecycle status and activation timestamp.

The transfer-specific route below is a deferred integration proposal, not part of the current Corporate core implementation slice.

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `GET /v1/organizations/{organizationId}/approval-policies` | filters → policy/version summary | Organization exists; page/filter valid | Organization admin or authorized member | not found/not visible, forbidden | Not applicable |
| `POST /v1/organizations/{organizationId}/transfers/{transferId}/approval-decisions` | `decision`, `reason`, optional `step` → `approvalId`, decision/status, history reference | Organization owns transfer; pending step exists; request remains bound to policy version selected at submission; sequential levels; maker differs from checker | Corporate verifies organization membership, mandate, role, step and actor | organization/transfer mismatch, no pending step, unauthorized actor, self-approval, terminal rejection, duplicate/conflicting decision | Required; duplicate same decision returns prior result; conflicting replay is `409` |

Per [ADR-007](../../decisions/ADR-007-configurable-corporate-approval.md), approval levels are sequential and all required levels must approve; rejection is terminal, resubmission creates a new request ID, and expiry/delegation are excluded from the MVP. Requests pin the immutable policy version selected at submission. Policy lifecycle and approver eligibility remain subject to the feature-spec clarifications. Approval decision is not itself a Ledger posting or settlement; Transfer integration is outside the Corporate Approval core slice.

## Transaction

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `GET /v1/transactions/{transactionId}` | none → generic operation state, status history and references | Valid ID | Resource scope inherited from owning operation; enforce caller/channel/org/branch | not found/not visible, forbidden | Not applicable |
| `POST /internal/transactions` | `operationType`, `idempotencyKey`, `correlationId`, request reference → `transactionId`, initial status | Supported operation type; idempotency key and payload consistent | Authorized Transfer/Payment service identity | invalid type, duplicate conflict, forbidden | Required; same key/same payload returns existing transaction |

Transaction is proposed as the generic lifecycle record; it must not become a second source of truth for transfer-specific state.

## Audit

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `POST /internal/audit/records` | actor, action, resource, result, correlation, timestamp → `auditRecordId`, recorded status | Required fields; redact secrets; timestamp format | Authenticated service identity; producer scope | invalid record, forbidden producer, storage unavailable | Required/deduplicated by stable event or command ID |
| `GET /v1/audit/records` | resource/actor/time filters + page → audit record page | Validate allowed filters and range | Explicit audit-read permission; tenant/org/branch scope as applicable | invalid filter, forbidden, out-of-range query | Not applicable |

If audit persistence is mandatory for an action, caller must not report success until the required durable audit write contract succeeds.

## Reporting

| Method / endpoint | Request → response | Validation | Authorization | Error cases | Idempotency |
|---|---|---|---|---|---|
| `GET /v1/reports/{reportType}` | report filters/date range/page → rows, generated-at, source watermark if available | Allowlisted report/filter; validate dates and page bounds; business-day rules OPEN | Role plus organization/account/branch/channel scope; enforce in Reporting | unknown report, invalid range, forbidden, projection lag/unavailable | Not applicable for read |
| `POST /v1/reports/{reportType}/exports` | filters and output format → `reportJobId`, accepted status | Allowed report/format; bounded range per future policy | Same report-specific authorization | invalid filter/format, forbidden, capacity failure | Recommended for duplicate export jobs |

Reporting is a projection/read model, not an authoritative source for account balance or Ledger data.

## Cross-service contract requirements

## Corporate Transfer Approval Enforcement

The Transfer first slice exposes:

| Route | Purpose |
|---|---|
| `POST /v1/transfers` | Create a transfer and synchronously submit it to Corporate Approval |
| `GET /v1/transfers/{transferId}` | Read the Transfer-owned approval state |
| `POST /v1/transfers/{transferId}/approval/refresh` | Refresh stored state from Corporate; requires `transfer:approval:refresh ORGANIZATION` |
| `POST /v1/transfers/{transferId}/payment/refresh` | Refresh stored payment state; requires `payment:reconcile ORGANIZATION` |
| `POST /v1/transfers/{transferId}/execute` | Reach the future execution adapter only when approval is `APPROVED` |
| `POST /v1/transfers/{transferId}/cancel` | Explicitly reject cancellation in this slice |

`POST /v1/transfers` requires organization-scoped authorization and an `Idempotency-Key`. The key is replayed only for the same actor, organization and operation payload. Corporate is called through `/v1/organizations/{organizationId}/approval-requests`; caller-supplied approval status is never trusted. Pending/rejected transfers cannot execute, and rejected approval is terminal.

Read access alone does not authorize either refresh route. Both refresh permissions are restricted until a separately controlled workflow is implemented; the generic Identity grant resolver does not issue them.

Ledger posting, Payment submission, provider callbacks, settlement and reversal are not implemented.

- Service-to-service authentication and authorization are mandatory; protocol choice remains OPEN.
- Forward `correlationId` through synchronous calls and events.
- Never trust caller-supplied role, organization or branch scope without owner-side authorization checks.
- Do not return or log secrets, access tokens, or unnecessary PII.
- Error codes, pagination, API versioning, rate limits, idempotency scope/retention, request signing and sensitive-data classification require approval before implementation.
- See [Business Rules](../domain/BUSINESS-RULES.md), [Bounded Contexts](../domain/BOUNDED_CONTEXTS.md), [Event Contracts](./EVENT-CONTRACTS.md) and [Open Decisions](../../decisions/open-decisions.md).
