# T017 — Admin account operations

**Plan item:** 3.5 · **Requirements:** REQ-017 · **Priority:** P3 · **Route:** `/accounts`

## Objective
Keep Admin account lookup and operations blocked until staff identity, ACCOUNT scope, operation rules, and audit are verified.

## T001 source-verified baseline
Account read/list is customer-SELF/Party-scoped. Block/unblock endpoints exist but require `account:manage` on the exact ACCOUNT resource; no Admin staff lookup or operation policy is established. Do not equate endpoint existence with Admin authorization. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Sequence
1. Verify current Account API permissions and confirm customer `SELF` access is not treated as staff access.
2. Define allowed search fields, masking, branch/resource scope, and staff authorization with backend owners.
3. Define per-operation state transitions, approvals, reason capture, audit, and idempotency where applicable.
4. Keep all unsupported reads/writes blocked; do not fabricate customer/account records.
5. Test cross-scope access denial and maker-checker where required.

## Acceptance
- UI reveals only backend-authorized, minimized account data.
- No block/unblock or account mutation is enabled before contract and controls exist.
- The customer-self endpoint is not reused as an Admin permission boundary.
