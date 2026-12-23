# T016 — Admin branch management

**Plan item:** 3.4 · **Requirements:** REQ-016 · **Priority:** P3 · **Route:** `/branches`

## Objective
Provide only the branch catalog or lifecycle behavior authorized for the Admin channel.

## T001 source-verified baseline
Branch Service exposes list, exact-ID read, and create. List is restricted to `branch:read` grants scoped to BRANCH; create requires `branch-service:branch-catalog-admin`. No update/delete controller or Admin-client mapping was verified. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Sequence
1. Verify Branch Service endpoints, client role mappings, branch scope, field visibility, and audit policy.
2. Separate read-only catalog capability from create/update/status mutations.
3. Keep all writes blocked until Admin permission and audit/maker-checker requirements are approved.
4. Never infer Admin access from Teller branch context or an existing service role.
5. Test scope denial and any approved read/write contract.

## Acceptance
- Read and write capability states are independently accurate.
- Branch context is supplied and authorized by backend.
- No branch mutation is enabled on UI-only checks.
