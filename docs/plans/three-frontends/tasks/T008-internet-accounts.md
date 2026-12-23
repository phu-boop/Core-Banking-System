# T008 — Internet Banking accounts

**Plan item:** 2.2 · **Requirements:** REQ-008 · **Priority:** P1 · **Route:** `/accounts`

## Objective
Provide a reliable customer account list/details view backed by verified Account APIs.

## T001 source-verified baseline
`GET /v1/accounts`, `GET /v1/accounts/{accountId}`, and `GET /v1/accounts/{accountId}/balance` exist. List access requires `account:read` on `SELF` for the caller's Party; detail access checks the returned account's Party. The available contract is posted balance, not available funds. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Sequence
1. Re-verify account list/detail and balance contracts, `SELF` authorization, account status values, and parser envelopes.
2. Integrate the server-side BFF and parse the full response envelope; preserve status and account ownership.
3. Display posted balance distinctly from available balance; show available balance only if a real authorized API defines it.
4. Provide loading, empty, malformed-response, forbidden, timeout, and retry states without exposing internals.
5. Test ownership denial and responsive account list/detail behavior.

## Acceptance
- No account outside the signed-in customer's authorized scope can be rendered.
- Balance semantics and currency are explicit.
- Invalid API responses fail visibly; no empty-success fallback masks errors.
