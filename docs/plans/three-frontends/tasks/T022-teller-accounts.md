# T022 — Teller account lookup

**Plan item:** 4.3 · **Requirements:** REQ-022 · **Priority:** P2 · **Route:** `/accounts`

## Objective
Keep account lookup blocked until a teller-scoped customer/account API and branch authorization are verified.

## T001 source-verified baseline
Account list requires the customer's `account:read` SELF grant; exact account read validates the account Party against that customer. There is no Teller-specific lookup scope in these routes. Account lifecycle mutation is a separate exact ACCOUNT grant and does not imply teller access. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Sequence
1. Verify employee/branch/customer identity contracts and the distinction from customer `SELF` access.
2. Require server-enforced branch/account scope, masked identifiers, and read audit policy.
3. Display account status/type and balances only when authorized by explicit teller contract.
4. Distinguish posted and available balance; never derive one from another.
5. Test unauthorized account and branch access.

## Acceptance
- No account is exposed solely because the teller knows an account identifier.
- Balance labels match backend semantics.
- Unsupported access remains blocked without fake records.
