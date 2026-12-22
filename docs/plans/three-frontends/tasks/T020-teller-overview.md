# T020 — Teller Portal overview and branch context

**Plan item:** 4.1 · **Requirements:** REQ-020 · **Priority:** P1 · **Route:** `/`

## Objective
Provide a teller-specific workbench and show employee/branch context only when verified by backend.

## T001 source-verified baseline
`GET /v1/identity/me` returns user ID, optional Party ID, and grants, but not a distinct employee profile/branch assignment. Branch Service can scope a user to explicitly granted branches; do not infer an employee's current branch without a verified assignment contract. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Sequence
1. Verify employee identity claims, employment status, branch assignment contract, and branch scope enforcement.
2. Keep branch context explicitly unverified when no authoritative assignment is available.
3. Show only workflow readiness derived from verified capability configuration/API responses.
4. Do not display mock drawer totals, customer queues, cash totals, or teller activity.
5. Test expired/revoked assignment, missing assignment, denied access, and responsive layout.

## Acceptance
- No branch is inferred from user-selected or client-controlled values.
- Financial workflows remain unavailable until identity/branch gates pass.
- No fake operational data is shown.
