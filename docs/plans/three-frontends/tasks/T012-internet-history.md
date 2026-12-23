# T012 — Internet Banking transaction history

**Plan item:** 2.6 · **Requirements:** REQ-012 · **Priority:** P3 · **Route:** `/transactions`

## Objective
Do not implement customer transaction history until an authorized, customer-scoped history API exists.

## T001 source-verified baseline
Transfer status is retrievable by a known transfer ID; Ledger exposes internal journal/balance/operation lookups, not a customer transaction list. Reporting has a generic scoped report API, but no transaction-history report type, customer ownership policy, or UI contract has been verified. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Gate and sequence
1. Search current service code/contracts for an explicitly authorized history endpoint and verify owner/resource scope.
2. Do not treat Ledger internal endpoints, balances, notifications, or transfer lookup as general history.
3. If no suitable contract exists, preserve an informative `BLOCKED` page and document backend work.
4. If a valid API is introduced, write a separate implementation plan for filters, pagination, details, redaction, and error semantics.

## Acceptance
- No fabricated history or data assembled from unrelated APIs.
- The route remains protected and explains the blocker.
- Any future implementation has tested ownership, pagination, and data minimization.
