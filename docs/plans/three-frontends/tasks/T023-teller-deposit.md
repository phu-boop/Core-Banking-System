# T023 — Teller cash deposit

**Plan item:** 4.4 · **Requirements:** REQ-023 · **Priority:** P3 · **Route:** `/cash/deposit`

## Objective
Do not implement a deposit form or operation until a complete teller cash-posting contract is verified.

## T001 source-verified baseline
No teller cash-posting endpoint/controller was found. `RetailTransferType.DEPOSIT` is part of the retail transfer model; the service posts a source-account-to-destination-account Ledger journal and is not a cash-drawer deposit. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Gate and sequence
1. Verify employee/branch authorization, target account status/ownership, currency and amount limits.
2. Require a dedicated cash command/API, server-side posting transaction, idempotency and replay semantics.
3. Verify audit, cash drawer implications, receipt contract, and timeout/unknown-outcome recovery.
4. Keep route blocked and do not call Ledger posting directly if any gate is missing.
5. Only after backend tests and policy approval, write a separate implementation plan for form, confirmation, submission, status, and receipt.

## Acceptance
- No fake deposit operation, success screen, or mock receipt.
- Timeout is not represented as a definitive failed deposit.
- Duplicate submission and unauthorized branch are prevented by backend contract.
