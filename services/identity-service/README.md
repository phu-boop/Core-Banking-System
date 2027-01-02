# Identity Service

Read-only identity mapping, principal resolution, and the shared Role/Permission Catalog. Keycloak owns interactive authentication, password management and token issuance. This service validates Keycloak access tokens, resolves a pre-provisioned `(issuer, subject)` mapping and returns its internal principal and effective scoped grants.

## Current scope

- `GET /v1/identity/me` returns `userId`, optional `partyId` and scoped grants.
- `GET /v1/identity/users` returns a bounded page of identity mappings and Role Assignment summaries within the caller's explicitly allowed Parties.
- `POST /internal/v1/principals:resolve` resolves a validated issuer/subject pair to the canonical active `userId`.
- `GET /internal/v1/principals/{userId}` returns only the canonical active principal reference.
- Only pre-provisioned mappings with status `ACTIVE` are accepted. Unknown and `DISABLED` mappings receive `403 Forbidden`.
- The user directory requires the `identity-service` audience, the `core-banking-web:user-directory-reader` client role, an active Identity mapping, and an active `identity_directory_party_access` row. It does not accept a caller-supplied Party scope; exact-user searches outside the allowlist return an empty result.
- Directory results contain only internal user ID, mapping status, Party ID, and Role Assignment role/scope/status/validity metadata. They do not include subject, email, names, credentials, tokens, or audit history.
- The runtime app role has read-only access to the Party allowlist. Grant/revoke management is a separate, out-of-band Identity process and has no API or browser write path in this slice.
- The shared catalog contains the ten default global roles and permission status metadata. No role is assigned to a default user.
- `account:read`, `branch:read` and `transfer:submit` are `ACTIVE` for the scoped retail transfer authorization slice. V10 publishes `RETAIL_CUSTOMER` v2 (account read and transfer submit) and v3 (branch read); use them only with the intended `SELF`, `ACCOUNT`, and `BRANCH` scopes.
- Role-derived grants are resolved from active, unexpired assignments to published role versions. Expired, revoked, draft-version and non-`ACTIVE` permissions are not returned. Assignment rows are the grant provenance; multiple assignments may resolve to the same effective grant without overwriting one another.
- Existing `authorization_grant` rows are preserved. Legacy permission codes missing from the catalog are inserted as `PENDING_IMPLEMENTATION`, so they remain stored but are not returned as effective grants.
- This service exposes no API to create, update or disable identity mappings, catalog entries, role assignments or grants. A separate private `identity-provisioner` workload implements the initial operator-controlled Role Assignment/revocation slice; it does not add write credentials to this read-only service.
- The runtime database role is read-only. Mapping and grant provisioning requires a separately approved privileged process; that process and its audit trail are not implemented here.
- This service does not store passwords, issue tokens, infer grants from client-supplied claims, or trust client-submitted organization/branch/permission context.
- Supported assignment scopes are `SELF`, `ACCOUNT`, `ORGANIZATION` and `BRANCH`. There is no `GLOBAL` scope; system-wide privileges are not assignable in this catalog version.
- Account Service's initial self-service account-read slice consumes `account:read` with `scopeType=SELF` and `scopeId` equal to the mapped `partyId`. The service also compares that Party ID with the account owner. Other resource-service authorization paths are not yet migrated from their provisional JWT claim conventions; see [ADR-013](../../docs/decisions/ADR-013-identity-authoritative-user-authorization.md).

## Configuration

When the service starts, Spring Boot automatically imports `services/identity-service/.env` when invoked from the repository root, or `.env` when invoked from the service directory. The file is optional and ignored by Git; operating-system environment variables and explicit Spring command-line arguments can still override its values. There is no need to `source` the file first.

Run from the repository root:

```sh
./mvnw -f services/identity-service/pom.xml spring-boot:run -Dspring-boot.run.profiles=local
```

All settings below are required at runtime. The `local` profile allows absolute HTTP or HTTPS OIDC issuer and JWKS URLs for local Keycloak; the default and `production` profiles require HTTPS. All profiles reject relative URLs and URLs containing credentials. Configure issuer and JWKS URLs for the same Keycloak realm; the audience must be present in issued access tokens.

Also set the database username/password in `.env` to match a provisioned database role; placeholder values are not usable credentials.

| Environment variable | Purpose |
|---|---|
| `KEYCLOAK_ISSUER_URI` | Exact expected `iss` claim for the realm |
| `KEYCLOAK_JWK_SET_URI` | HTTPS URL of the realm signing-key set |
| `IDENTITY_TOKEN_AUDIENCE` | Required audience for this service |
| `IDENTITY_DATASOURCE_URL` | PostgreSQL JDBC URL |
| `IDENTITY_DATASOURCE_USERNAME` | Read-only `identity_service_app` runtime role |
| `IDENTITY_DATASOURCE_PASSWORD` | Runtime role secret |
| `IDENTITY_SERVICE_PROVISIONER_PASSWORD` | Dedicated `identity_service_provisioner` password for provisioning workloads |

The service validates JWT signature, issuer, expiration, not-before, non-empty subject and configured audience. It does not expose Actuator endpoints other than health/liveness/readiness. Health endpoints are public; business routes require a bearer token.

## Database ownership

`database/bootstrap/identity-service-ownership.sql` creates the service migration and read-only runtime roles and the `identity_schema`. It is a one-time bootstrap for a fresh database and reads passwords from process environment variables:

- `IDENTITY_SERVICE_MIGRATOR_PASSWORD`
- `IDENTITY_SERVICE_APP_PASSWORD`
- `IDENTITY_SERVICE_PROVISIONER_PASSWORD`

Apply migrations explicitly as `identity_service_migrator`. The Flyway Maven plugin is configured for the Identity migration directory and `identity_schema`; provide the target JDBC URL and the migrator password through the process environment. Do not put the migrator password in a command-line argument or commit it:

```bash
export IDENTITY_DATASOURCE_URL='jdbc:postgresql://localhost:5432/core_banking'
read -r -s -p 'Identity migrator password: ' IDENTITY_SERVICE_MIGRATOR_PASSWORD
printf '\n'
export IDENTITY_SERVICE_MIGRATOR_PASSWORD
./mvnw -f services/identity-service/pom.xml flyway:validate
./mvnw -f services/identity-service/pom.xml flyway:info
./mvnw -f services/identity-service/pom.xml flyway:migrate
```

Expose only the migration URL and migrator password to the migration process; do not source a repository-wide environment file containing unrelated service secrets. For an existing database, inspect `flyway:info` and validate before migrating. Flyway applies only pending versioned migrations in order; when history is at V4, this includes V5 through V10. Do not edit or manually change Flyway history. Do not run the one-time ownership bootstrap against an existing database.

Flyway is disabled at application startup. `V1` creates the issuer/subject mapping and legacy scoped-grant tables; `V2` creates Identity resolution audit; `V3` adds the Permission/Role/Role Version/Role Assignment schema; `V4` seeds the shared catalog and default Role Versions; `V5` creates immutable provisioning request/approval state, external operation steps and append-only provisioning audit; `V8` creates the explicit operator-to-Party directory allowlist and grants the runtime app role read-only access; `V9` creates durable Retail seed state and grants its narrowly scoped runtime permissions; `V10` enables scoped retail transfer permissions and ACCOUNT assignments. Do not edit or rerun V1/V2/V3/V4 on an existing database. V4 is idempotent and does not update role assignments or existing grants. The runtime role receives `SELECT` on the catalog, assignments and directory allowlist, not write access or access to Flyway history/other schemas.

The separate `identity_service_provisioner` role receives table-specific provisioning-state DML and only the SELECT/Role Assignment DML required by the initial provisioning slice. It must not run Flyway, own the Identity schema or receive the runtime application's principal-resolution credential. Provisioning requests and audit are append-only for the provisioner; approvals are immutable and request status transitions are database-guarded. V6 adds the least-privilege mapping/catalog reads and assignment writes; V7 locks approvals and constrains status transitions. The Party allowlist is not writable by the runtime or provisioner role; its controlled grant/revoke process remains an operational prerequisite. The bootstrap is required before applying V5 on a fresh database; an existing database must have the role created and granted through the approved ownership procedure, not by the application runtime.

The operator workflow is documented in [Identity Provisioner](../identity-provisioner/README.md). It supports approved `SELF`, `ACCOUNT` and `BRANCH` Role Assignment/revocation commands; it does not create arbitrary Identity mappings, link Parties, change Keycloak users, or expose a browser write API.

For an existing database, run Flyway with the `identity_service_migrator` credentials after taking the normal database backup. Do not run the one-time ownership bootstrap again. For a fresh database, run the ownership bootstrap once, then apply Flyway as the migrator. Do not use the migration role as the runtime credential. Do not provision production mappings or role assignments until a controlled, auditable provisioning process is approved.

## Build and tests

Run from the repository root:

```sh
./mvnw -f services/identity-service/pom.xml verify
```

PostgreSQL integration tests use Testcontainers and require Docker. They verify principal resolution, denied unknown/disabled identities, Party-allowlisted directory reads, denied unscoped reads, least-privilege runtime access, unique issuer/subject mapping, catalog seed idempotency, legacy-data preservation, Role Version integrity/immutability, assignment expiry/revocation/provenance, rejected scopes, restricted-permission filtering and runtime schema permissions. Unit tests cover issuer, audience, subject and token-time validation.

## Container image

Package the service, then build the image:

```sh
./mvnw -f services/identity-service/pom.xml package
docker build -t identity-service:local services/identity-service
```

The local Keycloak realm and Minikube deployment scaffolding are under `deploy/local/` and `deploy/kubernetes/local/`. They are development-only and do not replace production identity-provider decisions.
