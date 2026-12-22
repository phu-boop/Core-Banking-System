# T009 — Internet Banking internal transfers

**Plan item:** 2.3 · **Requirements:** REQ-009 · **Priority:** P1 · **Route:** `/transfers/internal`

## Objective
Complete a safe retail internal transfer journey using the existing Transfer contract.

## T001 source-verified baseline
`POST /v1/transfers/internal` requires an `Idempotency-Key`; GET-by-ID and POST reconcile exist. Backend authorization checks `transfer:submit` on SELF, both account grants, and the processing-branch grant. The service validates owned active VND accounts and retains ambiguous Ledger outcomes as `PROCESSING`. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Sequence
1. Re-verify source/destination account checks, amount representation, fee behavior, branch processing, permission, idempotency, and status APIs.
2. Validate input and show an explicit review/confirmation before submission.
3. Submit through the existing same-origin BFF with backend-compatible idempotency and server-side token handling.
4. Display only authoritative accepted/pending/posted/failed/reconciliation states; timeout or unavailable service remains unknown/pending.
5. Verify status lookup/reconciliation and protect against duplicate submission and changed-payload key reuse.

## Acceptance
- No transfer claims failure solely from timeout or a downstream error with unknown posting state.
- Monetary values remain precise and the backend contract is not bypassed.
- Tests cover validation, confirmation, idempotency, denial, and uncertain outcomes.
