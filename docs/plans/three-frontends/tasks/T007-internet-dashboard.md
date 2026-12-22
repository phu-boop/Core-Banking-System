# T007 — Internet Banking dashboard

**Plan item:** 2.1 · **Requirements:** REQ-007 · **Priority:** P1 · **Route:** `/`

## Objective
Deliver a customer overview using only the signed-in customer's verified account and notification data.

## T001 source-verified baseline
The current dashboard can use customer Account list/balance and Notification inbox data. No authorized transaction-history list was found; do not add recent activity from transfer lookup, Ledger, or generic reports. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Sequence
1. Verify current dashboard component, Account/Notification APIs, customer ownership enforcement, and loading/error contracts.
2. Show customer overview and account summary; label Ledger values as posted balance only.
3. Show recent activity only if an authorized history API exists; otherwise omit it and link to the blocked history route.
4. Show notification summary only from the actual notification API and use explicit unavailable/empty states.
5. Validate responsive layout, amount formatting, protected route, and error/empty behavior.

## Acceptance
- No available balance is inferred from posted balance.
- No fake transaction/activity or notification is rendered.
- Only the authenticated user's backend-authorized resources appear.
