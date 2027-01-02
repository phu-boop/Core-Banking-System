# Frontend Gap Review and Incremental Plan

**Reviewed:** 2027-01-02  
**Status:** PARTIALLY IMPLEMENTED — the listed code/documentation tasks are recorded complete; live E2E remains pending runtime prerequisites. This dated plan is not a live verification result.
**Scope:** `teller-portal`, `admin-portal`, `internet-banking`, and their related feature specs  
**Constraint:** No CI/CD changes.

## Findings

- The declared Teller and Admin capabilities in `capabilities.mjs` are all marked `IMPLEMENTED`; no listed capability currently renders as a blocked feature.
- Internet Banking uses concrete routes/workspaces rather than the capability fallback. Its previously planned registration-status, corporate-approval-history, and scheduled-transfer edit/delete screens are present in the working tree.
- User provisioning is present end-to-end across Teller request creation/list/detail/cancel and Admin approve/reject/apply/activate workspaces. Maker-only pending cancellation is implemented; focused cancellation integration tests and Teller/API-contract checks pass.
- Account-opening maker-only pending cancellation is implemented across Account Service, Teller same-origin BFF and inline Teller workspace action, with migration V5, idempotency and audit; `AccountOpeningEndpointIntegrationTests` passes 10/10.
- User-provisioning documentation now distinguishes implemented API/authorization from historical schema sketches, unresolved live configuration, and unverified full integration tests. Account-opening documentation now distinguishes its 2026-12-23 baseline from the implemented Phase 1–4 scope, records current Teller/Admin routes and maker cancellation semantics, and keeps KYC/production decisions separate from completed implementation. The Phase 7 spec's IMPLEMENTED status and production-only deferrals are consistent; no stale blocked/partial labels were found there.
- Teller user-provisioning has focused helper tests for payload and retry behavior; browser/live E2E remains environment/decision dependent.

## Incremental Work Plan

### 1. Synchronize feature documentation — complete

- User-provisioning P0-4/UI/test status is aligned with implementation and focused test evidence.
- Account-opening pre-implementation notes are labeled historical and current routes/status are recorded.
- Phase 7 production-only deferrals remain explicit; source completion is not represented as live verification.

### 2. Focused portal behavior tests — complete

- Added Teller workspace behavior tests for new-customer payload mapping, existing-Party linking, acceptance by the API contract validator, and idempotency-key reuse/rotation on retry or edits.
- Prevented edits while a create request is pending so a successful response cannot clear fields changed during the request; the form exposes its busy state to assistive technology.
- Server and BFF response-body timeouts now map to `503 unavailable`; unreadable bodies map to `502 invalid_response`, while unexpected errors still propagate.
- Uses the existing Node test runner; no browser-test dependencies were added. These tests are not live E2E evidence.

### 3. Live verification — blocked on environment

- Run the cross-portal cash, limits/GL fee, scheduled runner, `TRANSFER_SETTLED`, and `P2P_RECEIVED` flows only after the required Cash secrets, Keycloak configuration, and services are actually available.
- Do not send secrets through chat or commit them.

### 4. Production readiness — blocked on decisions/evidence

- Resolve Kubernetes/provider and secret-store topology, SLO/alert targets, retention, RPO/RTO, and required owner approvals.
- Then record backup/restore, rollback, resilience, and release evidence.

## Current Execution

- [x] Audited capability metadata, fallback blocked-feature routes, and the tagged Teller user-provisioning workspace.
- [x] Implement maker-only cancellation for pending user-provisioning requests; focused integration tests and Teller/API-contract checks pass.
- [x] Reconcile stale feature-spec status and historical blocker labels.
- [x] Add focused Teller user-provisioning form/retry behavior tests; portal tests, typecheck, and lint pass.
- [x] Lock the Teller create form during submission to prevent losing concurrent edits.
- [x] Implement Account Opening maker-only cancellation: backend endpoint, migration V5, Teller BFF and inline UI action; `AccountOpeningEndpointIntegrationTests` passes 10/10.
- [x] Reconcile the account-opening feature spec with current API/UI/cancellation behavior; distinguish historical baseline from remaining production decisions.
- [ ] Complete live E2E after runtime prerequisites are met.

