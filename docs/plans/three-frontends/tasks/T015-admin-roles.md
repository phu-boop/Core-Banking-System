# T015 — Admin roles and permissions

**Plan item:** 3.3 · **Requirements:** REQ-015 · **Priority:** P3 · **Route:** `/roles`

## Objective
Keep role/permission management blocked until a governed public API and approval/audit process are verified.

## T001 source-verified baseline
The Identity Provisioner has an internal operator/approver flow for provisioning requests and assignments, but no public Admin Portal role-management API was found. Keep the browser disconnected from all `/internal/v1/provisioning` routes. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Gate and sequence
1. Verify permission catalog ownership, role assignment interfaces, principal/resource scope, and operator procedures.
2. Require Admin-specific authorization, dual approval where policy requires, before/after audit, reason capture, and immutable decision history.
3. Do not expose private provisioning endpoints or implement direct role-grant forms before the gate passes.
4. If prerequisites are absent, retain a blocked capability explanation and list backend work.

## Acceptance
- No frontend-only role assignment or authorization.
- No write is sent without an approved public contract and audit evidence.
- Any later live workflow has maker-checker and denial tests.
