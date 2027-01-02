# ADR-014: Role, Permission and Identity Grant Framework

- **Status:** ACCEPTED for the initial shared Role and Permission Catalog
- **Decision date:** 2026-11-26
- **Approval authority:** Project Owner
- **Approval record:** The Project Owner approved the implementation plan, canonical-code policy, legacy-grant handling and initial Role matrix on 2026-11-26, and the user-provisioning boundaries and CLI/private-interface baseline below on 2026-11-28. The Project Owner later approved the Party-link policy, private Identity lookup direction, fail-closed handling of unresolved Corporate Membership rows, and separate client-credentials clients/audiences/client roles for Corporate-to-Identity/Party calls.
- **Scope:** Identity authorization catalog and user grant provenance

## Context

[ADR-012](./ADR-012-phase-2-identity-party-corporate-branch.md) assigns identity mappings and grants to Identity & Access and requires resource-owning services to enforce authorization. [ADR-013](./ADR-013-identity-authoritative-user-authorization.md) makes Identity the source of user grants for the first customer account-read slice. Other resource-service operations still use transitional service-specific JWT claims.

Before this decision was implemented, the Identity schema contained only `user_identity`, `authorization_grant`, and `identity_audit`. Migrations V3/V4 now add the shared catalog, version, assignment, and seed model described below. The runtime Identity database role remains read-only. Corporate separately owns organization Membership and Mandate records used by approval workflows.

## Decisions

1. **Extend Identity Service; do not create another authorization service.** Identity owns the shared Permission Catalog, shared Role Catalog, Role versions, Role Assignments, and effective user grants.
2. **Use one shared Role Catalog in the initial scope.** Organization-specific Corporate Roles are not included. This constraint was selected by the Project Owner on 2026-11-26. Corporate continues to own organization Membership, `role_code`, and Mandate; these remain distinct from global Identity Roles.
3. **Keep effective grants as the runtime authorization representation.** Resource services consume grants and remain responsible for resource ownership, organization/branch isolation, transaction state, and other domain rules. Identity does not make resource-level decisions.
4. **Treat published Role versions as immutable.** A permission change creates a new version. Existing assignments do not silently acquire or lose permissions; migration between versions is explicit and audited.
5. **Treat each Role Assignment as the source for its derived grants.** Resolve grants from Role Assignment → published Role Version → Permission, deduplicating only the returned permission/scope tuple. Keep each assignment row independent; revoking or expiring one assignment must not remove a permission still supplied by another active assignment. Role-derived grants are not written into the legacy `authorization_grant` table.
6. **Use explicit resource scopes.** The initial vocabulary was `SELF`, `ORGANIZATION`, and `BRANCH`; migration V10 added `ACCOUNT` for exact account-resource checks. Do not add `PARTY`, `TRANSFER`, `REGION`, `GLOBAL`, inheritance, or implicit scope expansion without a separate decision.
7. **Fail closed.** Disabled principals, revoked assignments, unsupported scopes, and expired grant sources are not effective. Expiration must be checked when resolving permissions; a scheduled status update is operational cleanup, not the authorization boundary.
8. **Use explicit Permission lifecycle status.** Only `ACTIVE` permissions from published Role Versions are returned. `PENDING_IMPLEMENTATION` and `RESTRICTED` permissions are not effective. Do not promote a permission based only on a JWT claim or a database row.
9. **Keep provisioning controlled.** This implementation adds no public assignment or direct-grant API. The runtime read-only database role remains read-only; any future provisioning workflow needs a separately approved authority model, durable audit, and least-privilege writer identity.
10. **Preserve legacy grants without silently activating unknown codes.** Do not update or delete existing `authorization_grant` rows. Seed previously unknown codes as `PENDING_IMPLEMENTATION`; grant resolution returns a legacy row only when its catalog status is `ACTIVE`.
11. **Do not infer principal type from role category.** `CUSTOMER`, `EMPLOYEE`, `CORPORATE`, and `SYSTEM` are descriptive metadata only. Reliable principal classification and employee/branch associations require approved onboarding and source-of-truth contracts.
12. **Keep user provisioning out of the browser.** Designated internal operators use an operator CLI that calls a private Identity provisioning interface. Operators authenticate individually using dedicated Keycloak client roles outside the global Role Catalog. No browser-facing write UI or direct CLI-to-database access is approved. Use a separate provisioning workload and least-privilege database identity; the exact client/audience claim contract, database grants, and break-glass procedure remain to be specified. The runtime role and schema migrator are not ad-hoc operator credentials.
13. **Disable access at both identity layers.** The disable workflow first disables the local Identity mapping and then the Keycloak account; re-enable proceeds in the opposite order. Cross-system partial failures must be visible and retried/reconciled; they are not an atomic distributed transaction. Already-issued JWT access tokens may remain usable at resource services until expiry; disabling the mapping does not immediately revoke tokens at services that perform local JWT-claim authorization. Set the banking realm access-token lifetime to a maximum of five minutes; this bounds but does not eliminate the stale-token window and does not change refresh/session lifetime.
14. **Require owner validation for Party links.** A Party association must be validated through the Party Service owner API; an operator-supplied Party ID alone is not proof of existence, status, or type. The Project Owner approved allowing only `ACTIVE` `INDIVIDUAL` Parties as a user's Identity Party link; `ORGANIZATION` Parties remain the Corporate Organization owner's reference. The exact service-authenticated lookup contract remains to be specified.
15. **Use Identity `userId` as the Corporate Membership identity reference.** Corporate Membership should reference the canonical Identity user ID, not a bare external subject. The Project Owner approved private, service-authenticated Identity APIs for resolving the authenticated actor and validating target users; exact endpoints, audience/claims, and response contract remain open. Existing Membership rows require an evidence-based migration; do not infer issuer or create mappings from subject values alone. Unresolved rows must be preserved unchanged and fail closed for approval eligibility until manually resolved. Corporate Membership and Mandate remain Corporate-owned.
16. **Audit and dual-approve Role Assignment changes.** Provisioning audit must include actor, target, action, before/after values, reason, ticket/reference, timestamp, and correlation ID. Role Assignment grant/revoke requires a distinct second approver; mapping, Party-link, and disable/enable changes require ticket and audit but not a second approver under the current decision. Existing `identity_audit` does not yet contain all these fields or establish this workflow; audit storage, integrity, authorization, and recovery behavior remain prerequisites.
17. **Isolate provisioning from principal resolution.** Run provisioning in a separate `identity-provisioner` workload and operator CLI. The CLI has no direct database access; the provisioning workload uses a dedicated least-privilege database identity separate from `identity_service_app` and `identity_service_migrator`. No write credential is added to the ordinary Identity principal-resolution workload or frontend.
18. **Use separately governed Keycloak operator roles.** The CLI uses dedicated `operator` and `approver` client roles outside the global Role Catalog. An independent realm administrator assigns them. The provisioning workload's separate Keycloak service account is limited to `manage-users` in the `core-banking` realm; it must not be a realm administrator. Exact token audience and role-claim mapping remain open.
19. **Limit banking access-token lifetime.** Set the `core-banking` realm access-token maximum lifetime to five minutes. This bounds but does not eliminate the stale-token window for resource services that validate JWTs locally; refresh/session lifetime is separate, and this is not immediate revocation.

20. **Use dedicated machine authorization for owner-service lookups.** Corporate-to-Identity and Corporate-to-Party calls use separate client-credentials clients, audiences `identity-service` and `party-service`, and endpoint-specific client roles `identity-principal-resolver` and `party-reference-reader`. These service roles are outside the end-user Role/Permission Catalog. Private endpoints must enforce the corresponding client role from `resource_access`; audience validation or a generic authenticated token alone is insufficient. Concrete client IDs, endpoint paths, and role-assignment governance remain to be specified.

## Implemented logical model

The implemented fields and constraints are recorded in [Authorization Data Dictionary](../security/AUTHORIZATION-DATA-DICTIONARY.md). The model extends the existing Identity schema; it does not recreate `user_identity` or `authorization_grant`.

- `permission_catalog`: stable code and explicit `ACTIVE`, `PENDING_IMPLEMENTATION`, or `RESTRICTED` status.
- `role_catalog`: globally reusable Role definitions; no organization-owned Identity Roles.
- `role_version`: draft or published version; published versions are immutable.
- `role_version_permission`: permissions included in a specific Role version.
- `role_assignment`: user, published Role version, supported `SELF`, `ACCOUNT`, `ORGANIZATION`, or `BRANCH` scope, assigner and effective/revocation lifecycle.
- `authorization_grant`: existing legacy grant table; preserved, not used to materialize Role-derived grants.
- Role Assignment rows remain separate provenance sources; Identity resolves and deduplicates their effective tuples at read time.

The initial catalog includes all ten requested global roles. Retail Customer versions 1-3 are published by V4/V10; other initial versions remain `DRAFT`. Migration V11 activates `account:create`, `account:manage`, and `transfer:read`; V12 activates `party:read` and `party:update` only after owner-service checks are deployed. V13 registers `transfer:approval:refresh` as `RESTRICTED`; payment refresh uses the existing `payment:reconcile` permission, also `RESTRICTED`. V11/V12 abort if matching legacy grants or active Role Assignments exist. No migration publishes a Role Version or seeds a Role Assignment. The approved candidate matrix and permission lifecycle inventory are recorded in the data dictionary.

The `user_identity.party_id` relationship and scope IDs remain logical cross-service references without cross-schema foreign keys. Scope IDs must be validated against an authoritative owner API or approved provisioning workflow, not trusted solely because they appear in a request.

## Corporate approval boundary

Identity Roles may gate access to a general function, but do not grant Corporate Membership or approval eligibility. Corporate continues to verify active Membership and Mandate, the current approval step, and maker/checker separation. This implementation does not add custom organization Roles or replace Corporate's `role_code` and `mandate_scope` model.

## Consequences

- Permission definitions and role assignment become centralized without moving resource authorization out of the owning services.
- Existing legacy Identity grants remain stored. Only catalog entries with `ACTIVE` status are returned; unknown existing codes are preserved as `PENDING_IMPLEMENTATION`.
- Role Assignment rows provide grant provenance, so overlapping assignments can be revoked independently.
- Service-specific JWT claims remain only for operations with an explicitly documented transitional path; migrated Account/Branch/Transfer authorization does not fall back to those claims.
- Party GET/PATCH resolve current Identity grants and require a `SELF` scope matching the Identity-mapped Party. The implementation does not add the unsupported `PARTY` scope or grant staff cross-Party access.
- Transfer approval/payment refresh requires dedicated restricted permissions scoped to the stored Organization; `transfer:read` cannot authorize a state-changing refresh.
- Role categories do not prove a user's principal type, and the absence of `GLOBAL` means security/platform roles cannot yet be assigned system-wide.

## Not decided by this ADR

- Who may create/publish roles, assign/revoke roles, or issue direct grants, and whether approvals or separation of duties are required for those operations.
- Whether direct grants should be supported in a future controlled workflow, including lifetime and audit requirements.
- The exact Keycloak client IDs and role-assignment governance for the approved machine roles; the provisioning CLI's exact audience/role claims and controls over who may grant operator/approver roles; exact provisioning database grants and break-glass procedure.
- The retry, alert and maximum partial-state duration contract for cross-system lifecycle actions.
- Any stronger JWT revocation mechanism beyond the approved five-minute access-token maximum and Identity mapping disable.
- Exact Party owner API endpoint, response and failure/timeout behavior.
- Exact Corporate-to-Identity lookup endpoints and failure behavior, plus the read-only migration impact and manual-resolution procedure for existing Membership records.
- Durable provisioning audit schema/storage, access policy, integrity, retention and recovery procedure.
- Role-version migration policy for existing assignments.
- Authoritative customer/employee/corporate principal classification and employee-to-branch data source.
- Exact API contracts, operator workflow, idempotency requirements, and error responses.
- Grant cache policy, revocation latency, outage behavior for migrated services, and any event consumers.
- Whether `identity_audit` needs structured before/after state and reason fields.

## Implementation boundary

The initial catalog and resolver are implemented by Identity migrations V3/V4; V10 adds the `ACCOUNT` scope and activates the retail-transfer/branch-read permissions, V11 activates guarded Account/Transfer permissions, V12 activates guarded self-scoped Party read/update permissions, and V13 registers a restricted approval-refresh permission. No default user is assigned a Role. No public catalog, assignment or direct-grant API is included. Branch catalog creation uses a separately governed Keycloak client role; restricted transfer execution and refresh remain denied by generic Identity resolution.

## Related decisions

- [ADR-012](./ADR-012-phase-2-identity-party-corporate-branch.md) — Identity ownership, scopes, and resource-service enforcement.
- [ADR-013](./ADR-013-identity-authoritative-user-authorization.md) — Identity-authoritative grants for the initial Account read slice.
- [Logical ERD](../specifications/domain/ERD.md) and [Authorization Data Dictionary](../security/AUTHORIZATION-DATA-DICTIONARY.md).
