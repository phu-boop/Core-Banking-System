# User Access and Administration UI Plan

**Status:** In progress — Stage 1 complete; Stage 2 policy direction approved with implementation gates still open.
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
- The tool baseline is an operator CLI calling a private Identity provisioning interface. Operators authenticate individually through dedicated Keycloak client roles outside the global Role Catalog; exact audience/claim mapping remains to be specified.
- A distinct second approver is required for Role Assignment grant/revoke. Other mapping/Party-link/disable changes require a ticket and audit but do not require a second approver under the current decision.
- Disable Identity mapping first, then disable Keycloak. Re-enable Keycloak first, then activate the Identity mapping. Cross-system partial failures must be visible and reconciled; this does not immediately revoke existing JWTs.
- The provisioning API runs as a separate `identity-provisioner` workload with its own least-privilege database identity; the ordinary Identity principal API and CLI receive no write credential.
- A dedicated Keycloak CLI client uses `operator` and `approver` client roles. Only an independent realm administrator assigns those roles. The provisioning workload's Keycloak service account is limited to `manage-users` in the `core-banking` realm.
- **Approved:** Corporate-to-Identity and Corporate-to-Party machine calls use separate client-credentials clients, service audiences `identity-service` and `party-service`, and endpoint-specific client roles `identity-principal-resolver` and `party-reference-reader`. These are service authorities, not global end-user Roles or Permissions.
- Set the realm access-token lifetime to a maximum of five minutes. This limits but does not eliminate the stale JWT window; it does not imply immediate revocation or shorten refresh/session lifetime.
- Corporate Membership should reference the canonical Identity `userId`, not a bare external subject. Corporate lookup/verification and any required data migration must be designed before implementation.
- Identity controls whether its local mapping is active. A disable operation must disable both Keycloak login and the Identity mapping. Already-issued tokens can remain valid until expiry or provider revocation; affected resource services must not rely solely on Identity mapping disable while they still authorize JWT claims locally.
- Party association must be validated through the Party Service owner API. **Approved:** only an `ACTIVE` `INDIVIDUAL` Party may be linked to a user's Identity mapping; the exact service-authenticated lookup contract remains to be specified.
- **Approved:** Corporate uses private, service-authenticated Identity APIs to resolve the authenticated actor and validate target `userId` values; exact endpoints, audience/claims, and response contract remain open.
- **Approved:** Corporate Membership rows that cannot be uniquely verified against an active Identity mapping are preserved unchanged, reported for manual resolution, and fail closed for approval eligibility until resolved.
- Sensitive provisioning changes require an audit record containing actor, target, action, before/after values, reason, ticket/reference, timestamp, correlation ID, and a second approver for privileged Role Assignment changes.

These decisions do not by themselves define the exact OIDC role/audience claims, database grants, audit storage and recovery procedure, or authorization for sensitive reads. Do not use the runtime `identity_service_app` role or a browser-facing API for provisioning. Stage 3 and any administrative UI remain gated until those controls and the service-to-service contracts are specified and approved.

## Stage 1 — Show my Identity and access status — COMPLETE

**Goal:** Give the signed-in user an accurate explanation of their own Identity mapping and current grants using the existing principal endpoint.

- [x] Confirm the current `GET /v1/identity/me` response contract (`userId`, optional `partyId`, scoped grants).
- [x] Add a profile/access section to the signed-in frontend experience.
- [x] Show the current user's internal ID, whether a Party is linked, and the effective permission/scope list.
- [x] Distinguish an active mapping with no Party, an active mapping with no grants, forbidden/inactive mapping, invalid response, missing configuration, and unavailable Identity Service.
- [x] Keep access tokens and other secrets on the server; only render the minimum principal data needed by the UI.
- [x] Add focused frontend tests for the rendered states and verify existing login behavior remains unchanged.

**Acceptance:** A user can tell whether Identity recognized them, whether they are linked to a Party, and which permissions/scopes Identity returned. No state is presented as authorized when lookup failed.

## Stage 2 — Approve user-provisioning and administrator authority

**Goal:** Resolve the security and lifecycle decisions that block the provisioning tool and any administrative read UI.

- [x] Define who performs provisioning changes: designated internal operators use an out-of-band process; privileged Role Assignment changes require a second approver. Authorization to browse user records or audit history remains open.
- [x] Decide how administrator authority is scoped: provisioning is out-of-band; no system-wide administrator role or browser write UI is approved. `GLOBAL` remains unsupported.
- [x] Define the high-level user lifecycle: disable both Keycloak login and the Identity mapping; already-issued access tokens remain usable until expiry or provider revocation, so this is not immediate revocation at services still using local JWT claims.
- [x] Decide how a Party link is verified: use the Party Service owner API; only `ACTIVE` `INDIVIDUAL` Parties may be linked; exact service-authenticated contract remains open.
- [x] Decide whether Corporate Membership references the canonical Identity `userId` or the external `(issuer, subject)` pair: use `userId`; document the relationship without merging Membership/Mandate into the global Role Catalog.
- [x] Approve the tool baseline: an operator CLI calls a private Identity provisioning interface, with individually authenticated Keycloak client-role operators and approvers, no browser writes, no direct CLI-to-database access.
- [x] Define the second-approval boundary: a distinct approver is required for Role Assignment grant/revoke; other changes require ticket and audit.
- [x] Define lifecycle ordering: disable Identity then Keycloak; re-enable Keycloak then Identity; partial state is explicit and requires retry/reconciliation. Existing JWTs are not immediately revoked.
- [x] Define the high-level Keycloak operator roles: dedicated CLI client `operator`/`approver`; only a separate realm administrator may assign them. Exact audience/claim mapping remains part of the API contract.
- [x] Approve Corporate-to-Identity/Party machine authorization: separate client-credentials clients, service audiences, and endpoint-specific client roles outside the global catalog.
- [x] Separate the provisioning workload and database identity from the read-only principal API and migration identity.
- [x] Limit Keycloak administrative integration to `manage-users` in `core-banking`; do not grant realm administrator privileges to the provisioning service account.
- [x] Set the banking realm access-token maximum lifetime to five minutes; this is bounded revocation delay, not immediate token revocation.
- [ ] Define Role Assignment validation, audit storage/recovery, command idempotency, safe break-glass procedure, and JWT revocation expectations.
- [ ] Specify Identity lookup by `userId`, Party owner verification, and Corporate Membership/approver lookup contracts; plan an evidence-based migration for existing Corporate `subject` values.
- [ ] Record and approve these decisions and contracts in the relevant ADR/API docs before implementing provisioning operations.

**Gate:** Architecture, operator roles, approval boundary, lifecycle ordering, Keycloak admin scope, separate workload, and five-minute token lifetime are approved. Implementation is still blocked until the exact token audience/claim mapping, database/audit design, recovery controls, Party/Identity/Corporate service contracts, and existing Corporate Membership migration approach are specified. Do not create a public admin API, browser write UI, or use the schema migrator as an ad-hoc runtime provisioning identity.

## Approved provisioning-tool baseline — implementation details OPEN

The project owner approved this architecture baseline on 2026-11-28. This is not a complete API contract; implementation remains blocked by the open details below.

### Components and trust boundaries

1. **Operator CLI:** a separate command-line tool used by designated internal operators. It authenticates each human operator individually using the approved OIDC flow; it does not accept a caller-supplied operator name as proof of identity.
2. **Private Identity provisioning workload:** a private, non-browser workload owned by the Identity bounded context. Prefer a separate deployment from the read-only Identity principal API so its write credential and Keycloak administrative credential are not present in the regular principal-resolution process. It validates operator identity/authority, enforces policy and state transitions, and is the only application path that writes Identity mappings, Role Assignments, and provisioning audit records. No privileged database credential is distributed to the CLI.
3. **Dedicated storage authority:** the provisioning workload uses an `identity_service_provisioner` database identity separate from both `identity_service_app` and `identity_service_migrator`, restricted to the required DML operations/tables. Schema migrations remain a distinct process.
4. **Owner-service integrations:** Party links are checked with a service-authenticated Party owner API. Keycloak account disable/enable is performed using a dedicated, least-privilege Keycloak administrative integration. Corporate continues to own Membership and Mandate.

### Proposed operator flow

1. Operator A submits a change with target user, intended operation, exact scope/Role Version where applicable, reason, and change-ticket reference. A dry-run reports the resolved target and validation results without mutation.
2. For privileged Role Assignment changes, a distinct operator B approves the immutable request. Approval binds to the request contents; any changed field invalidates approval.
3. The tool submits the approved request to the private Identity interface. The backend revalidates the target, active/published Role Version, permission statuses, supported scope, Party/Organization/Branch references, expiry, actor and approver separation before applying.
4. Identity writes the state change and append-only before/after audit record atomically in its database transaction. Audit includes actor, approver, target, action, before/after values, reason, ticket, timestamp and correlation ID.
5. Cross-system lifecycle actions (Keycloak disable plus Identity mapping disable) are recorded as a recoverable operation with explicit partial/failure state. They are not represented as an atomic distributed transaction. An incomplete second step must be retried/reconciled and must alert an operator; never report full success while either side is incomplete.

### Security and policy constraints

- No browser-facing write UI, direct database access from the CLI, shared runtime credential, or use of the schema migrator for routine provisioning.
- No new permission code or `GLOBAL` scope is added to the Role Catalog. Operator authority comes from the approved Keycloak client roles and must be enforced only on the private provisioning boundary.
- Only published Role Versions with effective `ACTIVE` permissions may be assigned. Draft versions, restricted permissions, expired/revoked mappings, and unsupported scopes fail closed.
- The tool and API must not expose Keycloak credentials, access tokens, unnecessary PII, or unscoped user searches to operators.
- An Identity disable does not invalidate already-issued JWTs at services that only validate claims. Define a maximum token lifetime and operational revocation/reconciliation expectations before promising immediate access termination.

### Approved defaults and remaining technical proposals

- **Approved:** Separate `identity-provisioner` workload and CLI; no write credential in `identity-service` principal resolution or frontend.
- **Approved:** Dedicated Keycloak OIDC client for the CLI with distinct `operator`/`approver` client roles. A separate realm administrator, not an operator, assigns those roles. The provisioning interface validates client roles and an active `user_identity` mapping; these roles are not the global Role Catalog and do not become end-user permissions.
- **Approved:** Separate Keycloak service account limited to `manage-users` in the `core-banking` realm; do not grant realm administrator privileges to the provisioning workload.
- **Approved:** Five-minute maximum access-token lifetime for the banking realm. This bounds but does not eliminate the stale-token window for services validating JWTs locally; refresh/session lifetime remains separate.
- **Proposed:** New append-only provisioning audit table with actor, approver where applicable, target user, operation, minimal before/after authorization state, reason, ticket, result, timestamp and correlation ID. Do not store credentials, tokens, or full Party/customer profiles.
- For disabling, update Identity mapping first, then Keycloak; re-enable Keycloak first, then Identity. Persist a recoverable operation state and alert/reconcile incomplete external steps.
- Never migrate Corporate memberships by matching a bare `subject` without verified Identity mapping evidence. Add a read/validation contract before any Corporate schema migration.

### Remaining implementation contracts

- Define the exact Keycloak CLI client/audience/role claim contract and how operator authority is enforced without adding `GLOBAL` to the Role Catalog.
- Specify secure storage/rotation and exact Keycloak fine-grained permissions for the service account; cross-system action ordering is approved as above, but retry, alert, and maximum acceptable partial-state duration need an operational contract.
- Mapping disable alone cannot invalidate already-issued JWTs at locally authorizing services; stronger revocation remains a separate decision if the five-minute maximum is insufficient.
- Approve Identity, Party and Corporate service-to-service contracts, including `userId` lookup and the existing Corporate Membership migration.
- Approve the provisioning audit schema, append-only controls, audit-read authorization, retention, and recovery/break-glass procedure.

### Repository evidence and owner-approved policy directions — technical contracts open

The following are findings from the current implementation, not new APIs or approved behavior:

- **Identity:** `GET /v1/identity/me` resolves the authenticated token's `(issuer, subject)` to `userId`, optional `partyId`, and grants. Identity validates the `identity-service` audience. There is no lookup-by-`userId` or Corporate service contract today.
- **Identity service authorization:** Identity currently validates issuer, audience, and nonblank subject, but does not apply endpoint-specific service-role authorization. A valid `identity-service` audience alone is not a sufficient authorization contract for new principal lookup endpoints.
- **Party:** `GET /v1/customers/{partyId}` returns `partyId`, `partyType`, and `status`, but is guarded by the user permission `party:read`. Corporate configures a client-credentials registration with default scope `party.read` and calls this route; however, Party's JWT converter maps `party_permissions` and `realm_access.roles`, not OAuth scopes, and the checked-in realm config does not show a role mapping for that service account. Thus the current configuration does not establish that the Corporate service token is authorized for the route. There is no dedicated provisioning/owner endpoint. Party types are `INDIVIDUAL` and `ORGANIZATION`; statuses are `ACTIVE` and `INACTIVE`.
- **Corporate:** Membership persists an opaque `subject TEXT`. Membership creation accepts that value from the request, while approver eligibility and maker/checker identity compare issuer-qualified subjects. The Corporate schema is owned by Corporate; Identity must not migrate or write its tables.

Owner-approved policy directions:

1. **Identity principal resolution:** Corporate must not trust a caller-supplied subject or `userId` as proof of identity. Use private, service-authenticated Identity APIs to resolve the authenticated actor to an active canonical `userId` and separately validate target Membership `userId` values. Both operations fail closed on inactive/missing mappings. Candidate endpoints are `POST /internal/v1/principals:resolve` (verified issuer/subject claims from Corporate) and `GET /internal/v1/principals/{userId}` (minimal active-principal response). Exact service audience/claims and response shape remain open; do not broaden the existing `GET /v1/identity/me` audience implicitly.
2. **Corporate Membership:** Change the API input and stored membership reference from external `subject` to canonical `userId`. Store and compare the authenticated actor's canonical `userId` for Corporate audit and Maker/Checker checks. Keep Corporate `role_code`, Membership, Mandate, and approval policy authoritative. The Corporate migration must preserve Membership and Mandate rows and must not guess issuer/subject mappings.
3. **Party validation:** Add a private, service-authenticated Party owner lookup, tentatively `GET /internal/v1/parties/{partyId}/reference`, returning only the fields needed for validation: Party ID, type, and status. Only `ACTIVE` `INDIVIDUAL` Parties may be linked to a user's Identity mapping; `ORGANIZATION` Parties remain the Corporate Organization owner's reference. Do not grant broad user `party:read` solely to enable provisioning. The private service authority and response/failure contract remain open.
4. **Legacy Membership rows:** First run a read-only impact query after the Corporate schema has been initialized in the target database. Rows with a verified active Identity mapping may be converted by an explicit, audited Corporate migration. Rows that cannot be uniquely verified must remain unchanged and be reported for manual resolution; they must never be auto-mapped or silently dropped. Approval eligibility fails closed for unresolved legacy subjects until resolved.

For both private owner-service APIs, a dedicated machine-client audience plus endpoint-specific service authority is required; a generic client-credentials token or user Permission Catalog code is not sufficient. **Approved:** separate service clients, audiences `identity-service` and `party-service`, and client roles `identity-principal-resolver` and `party-reference-reader`, kept outside the global end-user Role Catalog. Identity and Party must explicitly authorize the corresponding `resource_access` client role on their private endpoints. Concrete client IDs, endpoint paths, response/failure contracts, and the role-assignment operator remain to be specified.

Owner approval received for the four policy directions above; this does not approve any database migration or production data change. No Corporate migration impact has been measured: the currently running local `core_banking` database has no `corporate_schema.membership` relation. Do not treat an empty/uninitialized schema as evidence that production or another environment has no Membership data.

### Draft private interface contract — OWNER APPROVAL REQUIRED

These are proposed internal operations for the CLI, not current endpoints:

| Operation | Purpose | Important controls |
|---|---|---|
| `POST /internal/v1/provisioning/dry-runs` | Preview a provisioning action and return resolved target, owner-service validation and approval requirements | Operator role; no mutation; 1 request payload hash and no credential/token fields |
| `POST /internal/v1/provisioning/requests` | Submit immutable request: create mapping, set Party link, assign/revoke Role Assignment, disable/enable mapping | Operator role; reason, ticket and idempotency key required; validate target and supported fields; no raw credential/token fields |
| `GET /internal/v1/provisioning/requests/{requestId}` | Read one request and its current approval/application state | Operator or approver role; no unscoped user search |
| `POST /internal/v1/provisioning/requests/{requestId}/approve` | Approve a pending Role Assignment grant/revoke | Approver role; distinct mapped `userId` from initiator; approval binds to immutable request hash |
| `POST /internal/v1/provisioning/requests/{requestId}/apply` | Apply an approved request or a ticketed single-operator action | Operator role; idempotent; revalidate all policy and owner-service checks immediately before apply |

Candidate machine-owner contracts:

| Method / endpoint | Caller authority | Response and rules |
|---|---|---|
| `POST /internal/v1/principals:resolve` | Corporate client; audience `identity-service`; client role `identity-principal-resolver` | Resolve issuer/subject supplied by the already-validated Identity token; return canonical `userId`, active status and no grants/PII |
| `GET /internal/v1/principals/{userId}` | Identity provisioning or approved Corporate client; audience `identity-service`; corresponding private client role | Return only active status and canonical `userId`; missing or inactive identity is `404` or `403`, never a success-shaped unknown |
| `GET /internal/v1/parties/{partyId}/reference` | Provisioning workload; audience `party-service`; client role `party-reference-reader` | Return `partyId`, `partyType`, `status`; provisioning accepts only `ACTIVE` + `INDIVIDUAL` |

Both private Identity endpoints must require an explicit `resource_access` client role and must not authorize by generic audience or OAuth scope alone. The Party reference endpoint must not expose customer profile fields.

Proposed request actions:

- `CREATE_MAPPING`: exact Keycloak issuer/subject for a pre-existing Keycloak user; never create credentials or accept passwords.
- `SET_PARTY`: target `userId` and Party ID; Party Service must validate existence, allowed type and status through an approved machine-authenticated contract.
- `ASSIGN_ROLE`: published `roleVersionId`, scope type/ID, `validFrom`, optional `expiresAt`; requires second approver; no `GLOBAL`.
- `REVOKE_ASSIGNMENT`: assignment ID and reason; requires second approver.
- `DISABLE` / `ENABLE`: target `userId`; call the approved Identity/Keycloak sequence and expose partial/reconciliation state.

Proposed execution requirements: the request is immutable after submission; application rechecks the active user mapping, exact Keycloak identity, published Role Version, permission statuses, scope, Party/Branch/Organization owner checks, and approver separation. Assignment changes and their audit commit atomically. Cross-system lifecycle work uses a durable state machine and idempotent retries. A completed result is returned only when all required steps are complete; otherwise return an explicit `202 Accepted` pending/partial state and operational correlation ID.

### Proposed provisioning state and audit model

This model is a design proposal and has not been migrated or granted to a runtime role.

- `provisioning_request`: immutable payload hash, canonical action, target, actor, reason, ticket, idempotency key, status, submitted timestamp and correlation ID.
- `provisioning_approval`: request ID, approver canonical Identity `userId`, approval timestamp, approval payload hash and distinct-actor constraint.
- `provisioning_operation`: request ID, current lifecycle state and external-system step state. A cross-system disable/enable operation is represented by one durable operation with separate steps.
- `provisioning_audit`: append-only actor, approver when applicable, target, action, minimal before/after state, reason, ticket, result, timestamp and correlation ID.
- `provisioning_request` and `provisioning_operation` statuses: `DRAFT` is not exposed as a submitted state; `PENDING_APPROVAL`, `APPROVED`, `APPLYING`, `COMPLETED`, `FAILED`, `REJECTED`, `CANCELLED`, `PARTIAL` are proposed for owner review.
- External disable/enable steps use `PENDING`, `SUCCEEDED`, `FAILED` and `RETRY_PENDING`; each step stores an operation ID and retry count, but not tokens or credentials.

Database authority:

- `identity_service_migrator` creates and later publishes the schema.
- `identity_service_provisioner` may insert/select/update only provisioning request, approval, operation and audit tables plus the narrowly required Identity mapping/Role Assignment DML; it must not own Flyway or read unrelated tables beyond `SELECT` for validation.
- `identity_service_app` remains principal-resolution-only and must not receive provisioning table DML.
- Audit tables are append-only to the provisioner: no update/delete grant; audit reads require a separate read policy not yet approved.

Idempotency and replay:

- Submission idempotency is scoped by actor + operation + canonical payload hash.
- Same key and same canonical payload replay the original request/response.
- Same key and different payload returns `409`.
- Apply idempotency is scoped by request ID and payload hash; repeated apply after `COMPLETED` returns the completed result.
- Approval is bound to the exact canonical request payload hash and cannot be reused after a request changes or is cancelled.
- `DRAFT` is only a CLI preview and is never persisted as an approved action.

No general user-search endpoint, permission-catalog write operation, Role Version publication operation, direct-grant operation, or browser-facing endpoint is included in this proposal.

## Stage 3 — Build controlled out-of-band Identity provisioning

**Goal:** Implement the CLI + private Identity interface only if the proposed design above is approved. No browser-facing provisioning API.

- [x] Select the operator CLI/private provisioning workload and individual Keycloak client-role authentication; do not reuse the application runtime or Flyway migration credential.
- [x] Add the Identity V5 provisioning state/audit migration and dedicated `identity_service_provisioner` bootstrap role; validate it with PostgreSQL integration tests.
- [x] Add private Identity principal resolution contracts for issuer/subject and canonical `userId`, protected by the `identity-principal-resolver` resource_access client role.
- [x] Add the private Party reference contract, protected by the `party-reference-reader` resource_access client role and limited to `partyId`, `partyType` and `status`.
- [ ] Specify operator commands, input validation, preview/dry-run, approval evidence, failure handling, and safe retry behavior.
- [ ] Implement user lookup suitable for operators without exposing unnecessary credentials, tokens, or PII.
- [ ] Implement approved mapping lifecycle operations and Party-link validation through the Party Service owner API.
- [ ] Implement Role Assignment and revocation using a published Role Version, supported scope, assigner, effective time, optional expiry, reason, ticket reference, second approver, and durable audit.
- [ ] Enforce operator authorization and approved scope in the provisioning tool; fail closed when owner services or audit storage are unavailable.
- [ ] Keep Corporate Membership/Mandate operations in Corporate and preserve its eligibility and Maker/Checker rules.
- [ ] Use a least-privilege provisioning identity separate from both the read-only runtime role and schema migrator; do not put privileged credentials in frontend configuration.
- [ ] Make retriable commands idempotent where approved, preserve existing grants/assignments, and fail closed on invalid scope, inactive principals, and unavailable owner services.
- [ ] Add backend unit and PostgreSQL integration tests for authorization, Party validation, audit, duplicate/retried commands, assignment expiry/revocation, and overlapping grant sources.

**Acceptance:** Only individually authenticated, approved operators can perform allowed changes; sensitive assignment changes have a second approver; every change is durably auditable; failed validation or dependency calls do not produce success-shaped results.

## Stage 4 — Build the Admin user-management UI

**Goal:** Any future administrative interface is read-only unless a new owner-approved decision explicitly authorizes browser provisioning. Read access itself must be authorized and scoped.

- [ ] Approve the audience, permission, and scope for administrative user lookup before building a list/search or detail view.
- [ ] Add a user list/search and user detail view using the approved lookup API and minimum necessary fields.
- [ ] Show mapping status, Party link, Role Assignments, scopes, validity dates, and relevant audit history.
- [ ] Do not add browser write actions for Party linking, Role Assignment, or disable/revoke under the current out-of-band decision.
- [ ] Display only scopes returned by the approved API; do not infer `GLOBAL` or expand a scope in the browser.
- [ ] Keep Corporate Membership/Mandate management separate or link to its approved Corporate workflow.
- [ ] Ensure access tokens and privileged credentials are never sent to or stored in browser code.
- [ ] Add frontend tests for authorized/denied reads, unavailable service, and empty or malformed data states.

**Acceptance:** The UI exposes no provisioning mutations under the current decision and clearly reports lookup authorization and service errors.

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
