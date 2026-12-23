# T021 — Teller customer lookup

**Plan item:** 4.2 · **Requirements:** REQ-021 · **Priority:** P2 · **Route:** `/customers`

## Objective
Keep lookup blocked until backend establishes teller identity, branch scope, customer search rules, and audit.

## T001 source-verified baseline
Party Service exposes `GET /v1/customers/{partyId}` with an exact `party:read` resource grant; no customer collection/search API or Teller branch-scoped lookup was found. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Gate and sequence
1. Verify staff identity and employee-to-branch assignment from backend.
2. Require a branch-scoped customer lookup API with PII minimization, rate limits, and audit events.
3. Define permitted search terms and avoid whole-customer-directory enumeration.
4. Keep page blocked if any prerequisite is missing; do not fabricate search results.
5. Test unauthorized branch, malformed input, rate limit, and redaction.

## Acceptance
- No customer search is sent through a customer-self endpoint.
- Results are branch-scoped and minimized by backend.
- Every lookup follows documented audit policy.
