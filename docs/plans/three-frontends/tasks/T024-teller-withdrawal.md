# T024 — Teller cash withdrawal

**Plan item:** 4.5 · **Requirements:** REQ-024 · **Priority:** P3 · **Route:** `/cash/withdrawal`

## Objective
Keep withdrawal blocked until available-funds, teller/branch, cash-drawer, posting, and audit contracts are verified.

## T001 source-verified baseline
No teller cash-withdrawal endpoint/controller or cash-drawer contract was found. `RetailTransferType.WITHDRAWAL` does not make the account-to-account retail transfer service a teller cash operation. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Gate and sequence
1. Verify employee identity/branch and account ownership/status enforcement.
2. Define available-funds semantics, fees, limits, cash drawer, and approval requirements with backend owners.
3. Require a dedicated command, idempotency/replay, transactional posting, audit, and receipt behavior.
4. Keep the route blocked; never substitute posted Ledger balance for available funds or call Ledger directly.
5. Only after backend contract tests, create the detailed interaction plan and validation cases.

## Acceptance
- No simulated cash withdrawal or balance calculation is presented.
- Uncertain backend outcome remains pending/unknown.
- Server enforces all resource and branch authorization.
