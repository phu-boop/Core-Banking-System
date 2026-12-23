# T018 — Admin operations monitoring

**Plan item:** 3.6 · **Requirements:** REQ-018 · **Priority:** P3 · **Route:** `/operations`

## Objective
Keep system monitoring blocked until an authenticated and data-classified operations API is available.

## T001 source-verified baseline
Reporting Service exposes generic scoped reports and exports requiring report-specific permissions. This does not establish health/incident aggregation, freshness semantics, or Admin operational authorization. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Gate and sequence
1. Verify whether an authorized aggregation API exists; do not call internal actuator/metrics endpoints from browser code.
2. Define freshness, stale/unavailable states, service identifiers, operational data classification, and permission scope.
3. If absent, preserve a blocked route and document the backend/operations API prerequisite.
4. If available, implement bounded polling and explicit last-updated/error states.
5. Test stale data and authorization denial.

## Acceptance
- No mock health metrics or fabricated incidents.
- Internal monitoring endpoints are not exposed through the portal.
- Every displayed state has authoritative source and freshness metadata.
