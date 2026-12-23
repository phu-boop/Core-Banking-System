# T026 — Teller transaction history

**Plan item:** 4.7 · **Requirements:** REQ-026 · **Priority:** P3 · **Route:** `/history`

## Objective
Keep teller history blocked until a branch/teller-scoped transaction query API is verified.

## T001 source-verified baseline
No Teller history endpoint was found. Transfer exposes known-ID retrieval; Reporting exposes generic scoped report queries but no verified Teller transaction-history contract; Ledger is internal. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Gate and sequence
1. Search transaction-owning services for an explicit teller-authorized history contract.
2. Define scope, allowed filters, pagination, status semantics, PII redaction, and audit.
3. Do not query Ledger internal endpoints or assemble history from unrelated sources.
4. Preserve blocked status and document the missing service capability when no API exists.
5. If delivered, plan and test authorized list/detail behavior separately.

## Acceptance
- No synthetic transaction history is rendered.
- Query scope is enforced by backend and tested across branches/tellers.
- Any implementation uses authoritative history state and safe error semantics.
