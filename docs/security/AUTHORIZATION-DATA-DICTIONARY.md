# Authorization Data Dictionary

**Status:** PARTIALLY IMPLEMENTED — the shared catalog, role versions, permissions, and seed migrations are implemented; catalog and assignment administration APIs remain deferred. **Migration source verified:** 2027-01-03. Live database state is UNVERIFIED.

## Identity schema

| Table | Columns and constraints | Runtime behavior |
|---|---|---|
| `identity_schema.user_identity` | `user_id UUID` PK; non-empty `issuer`/`subject`; optional `party_id`; status `ACTIVE`/`DISABLED`; unique `(issuer, subject)` | Only active mappings resolve. Party reference remains logical; no cross-schema FK. |
| `identity_schema.authorization_grant` | PK `(user_id, permission, scope_type, scope_id)`; scopes include `SELF`, `ACCOUNT`, `ORGANIZATION`, `BRANCH` | Existing grant rows are preserved. A row is returned only when its permission has catalog status `ACTIVE`. Role-derived grants are not written here. |
| `identity_schema.identity_audit` | `audit_id`, actor/action/resource/result/time/correlation ID | Current resolution audit; not yet a controlled Role-assignment audit workflow. |
| `identity_schema.permission_catalog` | Stable `permission_code` PK; status `ACTIVE`, `PENDING_IMPLEMENTATION`, or `RESTRICTED`; description and creation time | Only `ACTIVE` permissions can be effective. No wildcard or implicit permission inheritance. |
| `identity_schema.role_catalog` | Stable `role_code` PK; display name, descriptive category, description, status `ACTIVE`/`INACTIVE` | Shared global roles. Category is descriptive metadata, not proof of customer, employee, corporate-user, or system identity. |
| `identity_schema.role_version` | UUID `role_version_id` PK; role FK; positive version; `DRAFT`/`PUBLISHED`; created/published actor and time; unique `(role_code, version)` | DB triggers permit only DRAFT-to-PUBLISHED and reject updates/deletes after publication. |
| `identity_schema.role_version_permission` | PK `(role_version_id, permission_code)`; FKs to Role Version and Permission | Changes are rejected for a published Role Version. |
| `identity_schema.role_assignment` | UUID assignment PK; `user_id` FK; published `role_version_id` FK; scope type/id; status `ACTIVE`/`REVOKED`; `assigned_by`, `assigned_at`, `valid_from`, optional `expires_at`, revocation actor/time/reason | Scope constraint accepts `SELF`, `ACCOUNT`, `ORGANIZATION`, `BRANCH`; assignment trigger rejects draft/inactive Role Versions. Expired/revoked assignments are ignored at resolution. |
| `identity_schema.provisioning_request` | UUID request PK; actor/target; action; canonical JSON payload/hash; reason/ticket; lifecycle status; submitted/correlation time | Immutable after submission. Idempotency is unique per actor and key. |
| `identity_schema.provisioning_approval` | UUID approval PK; request FK; approver subject/user; payload hash; approval time | One approval per request; approver subject must differ from requester and payload hash must match. |
| `identity_schema.provisioning_operation` | Operation UUID; request FK; lifecycle status; retry count; start/completion/correlation fields | One durable operation per request for cross-system state. |
| `identity_schema.provisioning_step` | External step PK; operation FK; system/step/status/retry/error/time | Tracks Identity/Keycloak/Party steps; no credentials or tokens are stored. |
| `identity_schema.provisioning_audit` | Append-only audit UUID; actor/approver/target/action/before/after/reason/ticket/result/time/correlation | Updates and deletes are blocked by a PostgreSQL trigger. |

The Identity runtime role is granted `SELECT` on the catalog and assignment tables. It cannot write these tables or provisioning state. `identity_service_migrator` owns schema changes and catalog seed operations. `identity_service_provisioner` receives table-specific provisioning DML and append-only audit insert/read; it is not a migrator or runtime credential.

## Seeded Role Versions and matrix

V4 seeds these ten shared Roles. No Role Assignment is seeded, and no default user is assigned a privileged Role.

| Role | Current published permission set | State and intended scope |
|---|---|---|
| `RETAIL_CUSTOMER` | `account:read` | Published; usable with `SELF` or `ACCOUNT` assignments. |
| `RETAIL_CUSTOMER` | `account:read`, `transfer:submit` | Published by V10; use with `SELF` scope for retail transfer submission. |
| `RETAIL_CUSTOMER` | `branch:read` | Version 3, published by V10; use with `BRANCH` scope for processing branch authorization. |
| `CORPORATE_USER` | `organization:read`, `approval-request:submit` | DRAFT; proposed `ORGANIZATION` scope. This does not grant Membership, Mandate, or approval decisions. |
| `BANK_TELLER` | v5: `user-provisioning:request/read`, `account-opening:request/read`, `account-lifecycle:request/read`, `cash:deposit`, `cash:withdrawal`, `cash:read`, `receipt:read`, `receipt:reprint`, `party:lookup`, `branch:read` | Published versions v1-v5; v5 is the latest seed in V25 and is branch-scoped for Cash. Migrations do not seed Role Assignments. |
| `BRANCH_MANAGER` | v5: `user-provisioning:approve/read`, `account-opening:approve/read`, `account-lifecycle:approve/read`, `cash:approve/read`, `receipt:read`, `receipt:reprint`, `party:lookup`, `branch:read` | Published versions v1-v5; v5 is the latest seed in V25 and is branch-scoped for Cash. Migrations do not seed Role Assignments. |
| `CUSTOMER_SUPPORT` | `party:read`, `party:update` | DRAFT; Party read/update require exact Identity-mapped `SELF` scope. No staff or cross-Party scope is enabled. |
| `OPERATIONS_OFFICER` | `transfer:read`, `payment:reconcile`, `ledger:post`, `ledger:reverse` | DRAFT; Transfer read would require `ORGANIZATION` scope. Ledger posting/reversal and payment reconciliation are RESTRICTED. |
| `PAYMENT_OPERATOR` | `payment:submit`, `payment:reconcile`, `payment:outcome:read` | DRAFT; payment submission and reconciliation are RESTRICTED. |
| `BANK_AUDITOR` | `audit:read`, `report:account:read`, `report:transaction:read`, `report:audit:read`, `report:operational:read`, `ledger:balance:read` | DRAFT; proposed branch-scoped access only. |
| `SECURITY_ADMIN` | `identity:principal:read`, `identity:role:read/manage/assign/revoke`, `identity:grant:read/manage` | DRAFT; role/grant management is RESTRICTED. |
| `PLATFORM_ADMIN` | No permissions | DRAFT. No wildcard or system-wide authority is inferred. |

The `BANK_TELLER` v5 permission set does not include `account:create`; no branch-scoped teller-for-customer account-opening grant is seeded by V25.

Only permissions with status `ACTIVE` are returned by Identity. DRAFT versions cannot be assigned. A permission becoming `ACTIVE` does not publish a DRAFT Role Version; permissions must be reviewed and a version explicitly published. Published versions are immutable; permission-set changes require a new version.

## Permission status inventory

Statuses reflect Identity-backed authorization, not merely a JWT claim, API route, or existing database row.

| Status | Canonical codes | Evidence / limitation |
|---|---|---|
| `ACTIVE` | `account:read`, `account:create`, `account:manage`, `branch:read`, `party:read`, `party:update`, `party:lookup`, `transfer:submit`, `transfer:read`, `account-opening:request/approve/read`, `account-lifecycle:request/approve/read`, `cash:deposit`, `cash:withdrawal`, `cash:approve`, `cash:read`, `receipt:read`, `receipt:reprint` | Account creation requires `account:create SELF` matching the Identity-mapped Party; block/unblock requires exact `account:manage ACCOUNT`. Branch and Cash operations require enumerated `BRANCH` scope. Party read/update require exact `SELF` scope; `party:lookup` is the separate branch-scoped lookup permission. Corporate Transfer read requires `transfer:read ORGANIZATION`; Retail internal Transfer read/reconcile is submitter-only. Migrations do not seed Role Assignments. |
| `PENDING_IMPLEMENTATION` | `identity:principal:read`, `identity:role:read`, `identity:grant:read`; `party:create`, `party:self`; `branch:update`, `branch:admin`, `branch:manage`; `transfer:create`; `payment:outcome:read`; `ledger:balance:read`; `organization:create`, `organization:read`, `approval-request:submit`; `audit:read`; `report:account:read`, `report:transaction:read`, `report:audit:read`, `report:operational:read` | Other operations remain unimplemented or have no Identity-backed flow. Branch creation uses a separate `branch-catalog-admin` Keycloak client role, not `branch:admin`. |
| `RESTRICTED` | `identity:role:manage`, `identity:role:assign`, `identity:role:revoke`, `identity:grant:manage`; `transfer:execute`, `transfer:approval:refresh`; `payment:submit`, `payment:reconcile`; `ledger:post`, `ledger:reverse`; `membership:manage`, `approval-policy:manage`; `audit:write` | Sensitive operations require a separately controlled workflow. These permissions are never effective through the initial generic Role resolution. |

Existing runtime codes are kept canonical. Semantic aliases are not duplicated: Branch catalog creation uses the separately governed `branch-catalog-admin` client role and does not add a user permission; Corporate continues to use `organization:read` and `membership:manage` rather than duplicate `corporate:*` aliases; Reporting uses the four supported `report:<type>:read` codes rather than a blanket `reporting:read`. The codebase also has `customer:read` in an Identity test fixture only, not as a runtime authorization code.

## Grant resolution and provenance

1. Identity returns the union of active legacy grants and active Role-derived grants, removing duplicate `(permission, scope type, scope ID)` tuples from the response.
2. A legacy grant is returned only if its Permission status is `ACTIVE`. V4 preserves existing grant rows and inserts unknown legacy codes into the catalog as `PENDING_IMPLEMENTATION`; it does not delete or update the grant rows.
3. A Role-derived grant requires an active `user_identity`, active Role, published Role Version, `ACTIVE` Permission, active assignment, `valid_from <= now`, no revocation, and either no expiry or `now < expires_at`.
4. Each `role_assignment` row is an independent provenance source. Resolution does not materialize Role grants into `authorization_grant`; revoking/expiring one assignment therefore leaves an identical grant supplied by another active assignment.
5. No direct-grant API or provisioning workflow is implemented. No cross-schema foreign keys, global scope, inheritance, or implicit scope expansion are added.

## Corporate authorization boundary

Corporate Membership, `role_code`, Mandate, Maker/Checker and Approval Policy remain Corporate-owned. A global Role never independently establishes organization membership, mandate authority, or approval eligibility. Corporate still enforces active Membership/Mandate and its approval workflow.

## Migration and initialization

- V1/V2 are unchanged. V3 creates the additive catalog/version/assignment schema and runtime `SELECT` grants; V4 idempotently seeds Permissions and Roles; V5 adds provisioning request/approval/operation/step/audit state and provisioner table grants; V10 adds `ACCOUNT` scope and activates retail Transfer submission/Branch read; V11 activates scoped Account creation/manage and corporate Transfer read only when matching legacy grants and active assignments are absent.
- V22 seeds Account Opening permissions and publishes `BANK_TELLER` / `BRANCH_MANAGER` v2; V23 seeds branch-scoped `party:lookup` and publishes v3; V24 seeds Account Lifecycle permissions and publishes v4; V25 seeds Cash/Receipt permissions and publishes v5. These migrations do not create Role Assignments, so publication alone does not grant a user access.
- On a fresh database, run `database/bootstrap/identity-service-ownership.sql` once, then apply Flyway using `identity_service_migrator`.
- On an existing database, do not rerun ownership bootstrap; apply pending Flyway migrations using the migrator credentials. Do not use `identity_service_app` for migrations or provisioning.
- Application startup leaves Flyway disabled. See [Identity Service README](../../services/identity-service/README.md) for build and migration commands.
