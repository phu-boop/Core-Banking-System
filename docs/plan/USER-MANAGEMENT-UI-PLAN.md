# User Access and Administration UI Plan

**Status:** Proposed execution checklist; no tasks in this plan have been completed.
**Scope:** Make the signed-in user's Identity/access state visible, then build a controlled user-provisioning workflow for administrators.
**Out of scope:** Credentials/password management, token issuance, direct browser-to-database access, and Corporate approval decisions.

## Current baseline

- Keycloak authenticates users and issues tokens; Identity Service resolves a validated `(issuer, subject)` to `userId`, optional `partyId`, and scoped grants.
- The frontend already calls `GET /v1/identity/me` server-side. The access token must remain server-side.
- Identity Role/Permission catalog and Role Assignments exist, but no public user, mapping, role-assignment, or grant-provisioning APIs exist.
- Only `account:read` is currently `ACTIVE`; no Role Assignment is created for a default user.
- Supported scopes are `SELF`, `ORGANIZATION`, and `BRANCH`. There is no `GLOBAL` scope.
- Corporate Membership and Mandate remain Corporate-owned and are not replaced by Identity Roles.

## Approved direction

The project owner selected these directions on 2026-11-28:

- User provisioning authority remains with internal operators through a controlled out-of-band process; do not expose user/Role Assignment write actions in the browser.
- Corporate Membership should reference the canonical Identity `userId`, not a bare external subject. Corporate lookup/verification and any required data migration must be designed before implementation.
- Identity controls whether its local mapping is active. Keycloak remains the authentication and token issuer; exact disable/lockout synchronization and token/session revocation behavior still need definition.

These decisions do not by themselves define the operator identity, provisioning interface, audit/recovery procedure, or authorization for sensitive reads. Stage 3 and write operations in Stage 4 remain gated until those controls are specified and approved.

## Stage 1 — Show my Identity and access status

**Goal:** Give the signed-in user an accurate explanation of their own Identity mapping and current grants using the existing principal endpoint.

- [x] Confirm the current `GET /v1/identity/me` response contract (`userId`, optional `partyId`, scoped grants).
- [x] Add a profile/access section to the signed-in frontend experience.
- [x] Show the current user's internal ID, whether a Party is linked, and the effective permission/scope list.
- [x] Distinguish an active mapping with no Party, an active mapping with no grants, forbidden/inactive mapping, invalid response, missing configuration, and unavailable Identity Service.
- [x] Keep access tokens and other secrets on the server; only render the minimum principal data needed by the UI.
- [x] Add focused frontend tests for the rendered states and verify existing login behavior remains unchanged.

**Acceptance:** A user can tell whether Identity recognized them, whether they are linked to a Party, and which permissions/scopes Identity returned. No state is presented as authorized when lookup failed.

## Stage 2 — Approve user-provisioning and administrator authority

**Goal:** Resolve the security and lifecycle decisions that block write APIs and an Admin UI.

- [ ] Define who may create/disable Identity mappings, link a Party, assign/revoke a Role, and view audit history.
- [x] Decide how administrator authority is scoped: provisioning is out-of-band; no system-wide administrator role or browser write UI is approved. `GLOBAL` remains unsupported.
- [ ] Define the user lifecycle and synchronization behavior between Keycloak and Identity, including disable, deletion, lockout, and token/session revocation expectations.
- [ ] Decide how a Party link is verified through the Party owner boundary and how a link can be changed or removed.
- [x] Decide whether Corporate Membership references the canonical Identity `userId` or the external `(issuer, subject)` pair: use `userId`; document the relationship without merging Membership/Mandate into the global Role Catalog.
- [ ] Define assignment validation, effective/expiry/revocation behavior, audit fields/reasons, idempotency, and operator recovery procedures.
- [ ] Record and approve the decisions in the relevant ADR/API contracts before implementing administrative write operations.

**Gate:** The owner has selected out-of-band provisioning and `userId` as the Corporate reference. Do not start Stage 3 or Stage 4 write workflows until the operator identity/process, audit and recovery controls, identity lifecycle details, Party-link validation, and Corporate lookup/data-migration contract are specified and approved.

## Stage 3 — Implement controlled Identity provisioning APIs

**Goal:** Provide backend operations for the approved user-administration workflow.

- [ ] Specify the approved endpoints, request/response schemas, error behavior, and authorization checks; do not infer endpoints from this checklist.
- [ ] Implement user lookup suitable for administration without exposing unnecessary credentials, tokens, or PII.
- [ ] Implement the approved mapping lifecycle operations and Party-link validation.
- [ ] Implement Role Assignment and revocation using an active Role Version, supported scope, assigner, effective time, optional expiry, and reason/audit requirements.
- [ ] Enforce administrator authorization and scope at the backend; a hidden UI control is not an authorization boundary.
- [ ] Keep Corporate Membership/Mandate operations in Corporate and preserve its eligibility and Maker/Checker rules.
- [ ] Use a least-privilege provisioning identity separate from the read-only runtime database role; do not put privileged database credentials in frontend configuration.
- [ ] Make retriable commands idempotent where approved, preserve existing grants/assignments, and fail closed on invalid scope, inactive principals, and unavailable owner services.
- [ ] Add backend unit and PostgreSQL integration tests for authorization, Party validation, audit, duplicate/retried commands, assignment expiry/revocation, and overlapping grant sources.

**Acceptance:** Only an authorized administrator can perform approved changes; every change is auditable; failed validation or dependency calls do not produce success-shaped results.

## Stage 4 — Build the Admin user-management UI

**Goal:** Expose only the approved provisioning operations through a usable administrative interface.

- [ ] Add a user list/search and user detail view using the approved lookup API and minimum necessary fields.
- [ ] Show mapping status, Party link, Role Assignments, scopes, validity dates, and relevant audit history.
- [ ] Add only the approved Party-link, Role Assignment, and disable/revoke actions.
- [ ] Require explicit confirmation and a reason for sensitive changes; show validation and authorization errors clearly.
- [ ] Prevent unsupported scopes and invalid Role Versions in the UI while retaining backend validation as authoritative.
- [ ] Keep Corporate Membership/Mandate management separate or link to its approved Corporate workflow.
- [ ] Ensure access tokens and privileged credentials are never sent to or stored in browser code.
- [ ] Add frontend tests for permission-denied, validation, success, retry, and unavailable-service states.

**Acceptance:** The UI cannot grant authority beyond the approved API policy and clearly reports the outcome of each action.

## Stage 5 — End-to-end verification and rollout

- [ ] Verify login → Identity principal display → approved user-provisioning action → refreshed effective access.
- [ ] Verify changes to one assignment do not remove an identical grant still sourced by another active assignment.
- [ ] Verify expired/revoked assignments and disabled mappings do not produce effective access.
- [ ] Verify resource-owning services still enforce resource ownership and Corporate still enforces Membership/Mandate and Maker/Checker independently.
- [ ] Run Identity and relevant service tests, frontend tests, lint, type-check/build, and migration validation.
- [ ] Document local initialization, administrator operating procedure, rollback/recovery, and audit review.
- [ ] Roll out first to local/test environments; production rollout requires separate security and operational approval.

**Acceptance:** The complete flow is tested across frontend, Identity, owner services, database permissions, and audit behavior; no production provisioning occurs without the approved rollout gate.

## Dependencies and references

- [ADR-012 — Phase 2 Identity, Party, Corporate and Branch](../adr/ADR-012-phase-2-identity-party-corporate-branch.md)
- [ADR-013 — Identity-Authoritative User Authorization](../adr/ADR-013-identity-authoritative-user-authorization.md)
- [ADR-014 — Role, Permission and Identity Grant Framework](../adr/ADR-014-role-permission-and-identity-grant-framework.md)
- [API Contracts](../api/API-CONTRACTS.md)
- [Authorization Data Dictionary](../database/AUTHORIZATION-DATA-DICTIONARY.md)
- [Identity Service README](../../services/identity-service/README.md)
