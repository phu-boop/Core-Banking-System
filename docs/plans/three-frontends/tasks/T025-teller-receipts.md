# T025 — Teller receipts

**Plan item:** 4.6 · **Requirements:** REQ-025 · **Priority:** P3 · **Route:** `/receipts`

## Objective
Keep receipt lookup/reprint blocked until receipt ownership, authoritative content, retention, and audit contracts are verified.

## T001 source-verified baseline
No receipt controller or receipt retrieval/reprint API was found in the service source inventory. A receipt must not be synthesized from a transfer form or unconfirmed posting. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Sequence
1. Verify whether receipts are generated/retrieved by the transaction-owning service and how identifiers are issued.
2. Define teller/branch authorization, privacy, retention, correction/reprint policy, and audit requirements.
3. Link a receipt only to an authoritative transaction result; never generate one for unconfirmed posting.
4. Keep route blocked if any contract is absent.
5. Test unauthorized retrieval, missing receipt, reprint audit, and content masking.

## Acceptance
- No locally fabricated receipt or financial record.
- Receipt data reflects backend-confirmed transaction state.
- Reprint/correction behavior is audited and permission-checked.
