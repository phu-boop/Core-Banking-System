# T004 — Verify API contracts and BFF boundaries

**Plan item:** 1.4 · **Requirements:** REQ-004 · **Priority:** P1

## Objective
Establish safe, explicit integration boundaries for verified backend capabilities without creating a gateway or inventing APIs.

## Sequence
1. Inventory existing same-origin BFF routes and map each to its backend contract.
2. Reuse typed runtime validation; preserve response envelopes and surface malformed responses as errors.
3. Verify server-side bearer-token use, no-store caching, bounded timeouts, safe error mapping, and mutation origin checks.
4. Confirm financial mutation idempotency and unknown-outcome recovery match backend semantics.
5. For unsupported features, document missing APIs and keep the route blocked; do not create placeholder handlers.

## Acceptance
- Every live BFF route has a documented backend contract, permission, scope, timeout, and error behavior.
- No access token is exposed to browser JavaScript and no private provisioning or Ledger-internal API is proxied to UI.
- Contract tests cover valid and malformed payloads and relevant authorization failures.
