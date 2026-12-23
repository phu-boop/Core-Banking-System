# Requirements Quality Checklist

## Requirement ID Coverage

- [x] Requirements use the `REQ-XXX` format.
- [x] Requirement IDs are unique within this feature.

## Testability

- [x] Each requirement has an observable pass/fail outcome.
- [x] Acceptance scenarios use Given-When-Then form.

## Completeness

- [x] Scope includes posted balance only and excludes available balance, transactions, and mutations.
- [x] Zero, unavailable, malformed response, and cross-Party cases are covered.
- [x] Success criteria are measurable and user-facing.

## Constitution Alignment

- [x] Ledger remains the authority for posted balance.
- [x] Account Service enforces the caller's Identity-resolved Party scope.
- [x] No cross-schema query or financial mutation is introduced.
- [x] Access tokens and service credentials remain server-side.
