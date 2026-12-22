# T014 — Admin user directory and provisioning

**Plan item:** 3.2 · **Requirements:** REQ-014 · **Priority:** P2 · **Route:** `/users`

## Objective
Enable only the directory behavior supported by an Admin-specific, scoped API; keep provisioning private until an approved workflow exists.

## T001 source-verified baseline
`GET /v1/identity/users` exists, but requires `core-banking-web:user-directory-reader` plus active Party-scoped access. Identity's authority converter maps that client role; no Admin-client role mapping was verified. Provisioning endpoints are under `/internal/v1/provisioning` and require `operator`/`approver`. See [T001 evidence](../BASELINE-VERIFICATION.md#2-existing-api-contracts-and-authorization).

## Sequence
1. Verify current directory controller, client roles, Party allowlist, response fields, and scope limitations.
2. Confirm a dedicated Admin client/permission and permitted search fields before connecting the route.
3. Minimize personal data and add pagination, filtering, audit, and denial behavior only as supported by contract.
4. Keep create/disable/role-grant actions blocked; never call private Identity Provisioner endpoints from the browser.
5. Test out-of-scope search and data redaction.

## Acceptance
- Directory results remain within backend-authorized scope.
- No provisioning write is exposed without approved API, permission, audit, and maker-checker policy.
- Blocked controls are absent, not merely hidden.
