# Identity Provisioner PostgreSQL Role Audit

**Scope:** Read-only audit of `identity_service_provisioner` bootstrap, Docker Compose initialization, Flyway dependencies, and runtime configuration. No database or container changes were made.

## 1. Executive summary

The missing role is confirmed in the active local `core_banking` database. A read-only query connected as `postgres` found `identity_service_app` and `identity_service_migrator`, but no `identity_service_provisioner`. `identity_schema` exists, Flyway history has successful V1–V4 only, and `identity_schema.retail_seed_run` does not exist.

The intended normal local creator is `deploy/local/postgres/init/10-create-service-roles.sh`, mounted by Compose into PostgreSQL's `/docker-entrypoint-initdb.d`. Its `identity_service_provisioner` creation block was added on 2026-11-30. The named volume `core-banking-local_postgres-data` was created on 2026-11-23, before that block existed. PostgreSQL's current startup log says the data directory already contains a database and initialization is being skipped. Consequently, the mounted script is not replayed for this existing volume.

This root cause is confirmed by the repository history, current volume metadata, PostgreSQL startup log, and live read-only database inspection. An out-of-band manual `DROP ROLE` cannot be ruled out from repository evidence, but no evidence of one was found.

## 2. Root cause and role creation lifecycle

### Confirmed findings

1. The local Compose PostgreSQL service uses `postgres:17.12`, passes `IDENTITY_SERVICE_PROVISIONER_PASSWORD` into the container environment, mounts `./postgres/init` read-only at `/docker-entrypoint-initdb.d`, and persists data in `postgres-data` ([Compose file](../../../deploy/local/docker-compose.yml#L3-L44)).
2. The init script creates the role with `LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS`, if it does not already exist. It then grants `USAGE` on `identity_schema` ([role init block](../../../deploy/local/postgres/init/10-create-service-roles.sh#L69-L79)).
3. Git history shows the role-creation block was introduced by commit `5aa1266` on 2026-11-30. The current named volume reports creation time 2026-11-23. The Postgres container currently mounts that volume and the init directory.
4. Current Postgres logs contain: `PostgreSQL Database directory appears to contain a database; Skipping initialization`. Thus the current container did not execute init scripts on startup.
5. Live SQL read only: database `core_banking`, PostgreSQL 17.12, connected as `postgres` over a local Unix socket; `identity_schema` exists. The only `identity_service%` roles are `identity_service_app` and `identity_service_migrator`. Flyway history has successful versions 1, 2, 3 and 4. `to_regclass('identity_schema.retail_seed_run')` returns `NULL`.
6. The PostgreSQL volume predates the role stanza in the script. Since the entrypoint skips initialization for an existing data directory, the new stanza cannot create a role in this volume automatically.

### Bootstrap mechanisms

- **Compose first-initialization mechanism:** `10-create-service-roles.sh`. It uses the role password from `IDENTITY_SERVICE_PROVISIONER_PASSWORD`, creates the role only if absent, and grants schema usage. Compose makes the script available at the standard init directory, but PostgreSQL init scripts run only when initializing an empty data directory. The persistent volume means editing or remounting this script does not replay it.
- **Identity Service ownership bootstrap:** `services/identity-service/database/bootstrap/identity-service-ownership.sql` also creates the same role and grants schema usage ([file](../../../services/identity-service/database/bootstrap/identity-service-ownership.sql#L1-L40)). It is a one-time fresh-database bootstrap, is **not mounted** by Compose, and has unconditional `CREATE ROLE`/`CREATE SCHEMA` statements. It is not safe to rerun against the existing database.
- The ownership script is used by isolated Testcontainers setup; the production/local migration contract says bootstrap is performed separately from Flyway ([Identity Service README](../../../services/identity-service/README.md#L51-L57)). It does not replace the Compose init path for an already-initialized local volume.

## 3. Docker initialization analysis

The Compose file specifies:

- PostgreSQL image `postgres:17.12`.
- `POSTGRES_DB=core_banking`, configurable superuser, and passwords for the migrator, app, provisioner, other service roles and Keycloak in the container environment ([Compose file](../../../deploy/local/docker-compose.yml#L4-L34)).
- Persistent named volume `postgres-data` at `/var/lib/postgresql/data`.
- Read-only bind mount `./postgres/init:/docker-entrypoint-initdb.d:ro`.
- `pg_isready` health check against `core_banking` ([Compose file](../../../deploy/local/docker-compose.yml#L35-L44)).
- Only Keycloak has a Compose dependency on PostgreSQL health; the Java Identity Provisioner is not a Compose service in this file.

The active container's init mount is present and read-only. That proves the script is available to the container now, **not** that it ran against the existing data volume. The volume date and startup log confirm initialization was skipped. The health check verifies PostgreSQL readiness, not whether all expected application roles exist.

## 4. Password configuration flow

| Purpose | Variable | Source / consumer |
|---|---|---|
| Create PostgreSQL login | `IDENTITY_SERVICE_PROVISIONER_PASSWORD` | `deploy/local/.env` → Compose PostgreSQL environment → `10-create-service-roles.sh` ([Compose](../../../deploy/local/docker-compose.yml#L11-L13), [script](../../../deploy/local/postgres/init/10-create-service-roles.sh#L69-L74)) |
| Connect Identity Provisioner | `IDENTITY_PROVISIONER_DATASOURCE_PASSWORD` | Spring datasource configuration ([application.yml](../../../services/identity-provisioner/src/main/resources/application.yml#L4-L8)) |
| Fresh Identity schema bootstrap | `IDENTITY_SERVICE_PROVISIONER_PASSWORD` | Supplied to `psql`; read with `\getenv` by the separate ownership SQL ([bootstrap](../../../services/identity-service/database/bootstrap/identity-service-ownership.sql#L1-L4), [README](../../../services/identity-service/README.md#L51-L57)) |

These are different variable names in separate processes. Compose does not run the Java Provisioner or automatically forward the PostgreSQL container environment to that process. The operator must supply the **same intended secret** to the Provisioner runtime under `IDENTITY_PROVISIONER_DATASOURCE_PASSWORD`. The application defaults its username to `identity_service_provisioner`; its datasource URL, username and password are configured at [application.yml](../../../services/identity-provisioner/src/main/resources/application.yml#L4-L8). There is no explicit Hikari pool tuning in that file; Spring Boot's datasource auto-configuration supplies the pool defaults.

The init SQL does not print the password. Compose still places it in the PostgreSQL container environment, which is inspectable by actors with Docker-daemon access. The Compose `.env.example` contains placeholders rather than production credentials ([example](../../../deploy/local/.env.example#L17-L20)).

## 5. Runtime privileges and least privilege

Role attributes are restricted in both bootstrap mechanisms. Neither migration nor runtime role needs superuser, database/schema ownership, role-management, database-creation, replication, or RLS-bypass attributes.

Expected provisioner permissions after V5–V9:

| Object | Required privilege | Evidence |
|---|---|---|
| `identity_schema` | `USAGE` | Compose role bootstrap or Identity ownership bootstrap |
| `provisioning_request` | `SELECT`, `INSERT`, `UPDATE` | V5 |
| `provisioning_approval` | `SELECT`, `INSERT`; V7 explicitly revokes `UPDATE` | V5, V7 |
| `provisioning_operation`, `provisioning_step` | `SELECT`, `INSERT`, `UPDATE` | V5 |
| `provisioning_audit` | `SELECT`, `INSERT` | V5 |
| `user_identity`, permission/role catalogs, role assignments | `SELECT` | V6 |
| `role_assignment` | `INSERT`, `UPDATE` in addition to `SELECT` | V6 |
| `retail_seed_run` | `SELECT`, `INSERT`, `UPDATE` | V9 |
| `user_identity` for Retail seed mapping | `INSERT` in addition to V6 `SELECT` | V9 |

Sources: [V5 grants](../../../services/identity-service/src/main/resources/db/migration/V5__create_provisioning_state.sql#L199-L207), [V6 grants](../../../services/identity-service/src/main/resources/db/migration/V6__grant_provisioner_identity_and_assignment_access.sql#L1-L11), [V7 approval restriction](../../../services/identity-service/src/main/resources/db/migration/V7__lock_provisioning_approvals_and_status_transitions.sql#L10-L16), and [V9 grants](../../../services/identity-service/src/main/resources/db/migration/V9__create_retail_seed_workflow.sql#L100-L103).

No sequence grant is required by these migrations or the inspected application flow: IDs are UUIDs supplied by the application, and timestamps use `CURRENT_TIMESTAMP` defaults. The migrations grant no direct function privileges. Trigger functions are attached to tables by the migrations; the Provisioner integration tests exercise the workflow under the provisioner database role, including protected table updates.

Live inspection shows `identity_service_app` and `identity_service_migrator` have restricted role attributes. The app has only its existing table grants. The provisioner role is absent, so it has no live grants. The schema ACL contains app `USAGE` and migrator owner rights; no provisioner schema grant exists because the role is missing.

## 6. Flyway dependency and compatibility analysis

- Identity Service owns `identity_schema` and its `db/migration` sequence. Application startup disables Spring Flyway; explicit migration uses `identity_service_migrator` ([Identity application config](../../../services/identity-service/src/main/resources/application.yml#L1-L18), [migration instructions](../../../services/identity-service/README.md#L59-L75)).
- Identity Provisioner has Flyway disabled and uses `identity_service_provisioner` only for runtime database access ([Provisioner application config](../../../services/identity-provisioner/src/main/resources/application.yml#L4-L9)).
- V5 creates provisioning tables and then grants privileges to `identity_service_provisioner` ([V5](../../../services/identity-service/src/main/resources/db/migration/V5__create_provisioning_state.sql#L199-L207)). V6 also grants to it ([V6](../../../services/identity-service/src/main/resources/db/migration/V6__grant_provisioner_identity_and_assignment_access.sql#L1-L11)); V7 revokes update permission on approvals ([V7](../../../services/identity-service/src/main/resources/db/migration/V7__lock_provisioning_approvals_and_status_transitions.sql#L15-L16)); V9 grants seed workflow permissions ([V9](../../../services/identity-service/src/main/resources/db/migration/V9__create_retail_seed_workflow.sql#L100-L103)).
- Thus the role must exist **before V5**, not merely before the Provisioner starts or before V9. The reported V5 `42704` is consistent with the first grant referencing a nonexistent role. PostgreSQL/Flyway run versioned migrations transactionally where supported; nevertheless, inspect `flyway_schema_history` and pending objects before retrying rather than manually editing history.
- The current database confirms only V1–V4 succeeded. V5–V9 are not recorded as successful; the seed table is absent. Once the role is provisioned, the migrator can apply pending migrations in sequence, subject to the usual `flyway:validate` result and any independent migration errors.

## 7. Idempotency and existing-volume safety

### `10-create-service-roles.sh`

- Role creation uses `WHERE NOT EXISTS (...) \gexec`; rerunning its role creation branch does not fail merely because the role already exists.
- `CREATE SCHEMA IF NOT EXISTS` is used. It does not repair ownership if the schema already exists under a different owner.
- Grants and `REVOKE ALL ... FROM PUBLIC` can change existing ACLs when rerun; it also runs across all service schemas and performs `ALTER DATABASE keycloak OWNER TO keycloak`.
- The script requires all service password environment variables and the Keycloak password before its full run can complete. Existing roles are not reconciled to new passwords or attributes because the `CREATE ROLE` is skipped.
- Therefore, it is partially idempotent for fresh bootstrap repeat protection, but **not a narrowly scoped or safe repair procedure to rerun wholesale against the existing database** without reviewing all side effects.

### `identity-service-ownership.sql`

It uses unconditional `CREATE ROLE` and `CREATE SCHEMA`, with no existence guards, so rerunning against the current database will fail on existing roles/schema. It is explicitly a one-time bootstrap for a fresh database and is not safe for this existing volume.

## 8. Inconsistencies and risks

1. The active database volume predates the role-creation stanza, and first-init scripts are skipped on restart. This is the confirmed operational gap.
2. The Compose health check can report PostgreSQL healthy while the application-specific provisioner role is absent.
3. Role bootstrap password variable and runtime datasource password variable differ. They must be deliberately synchronized across separate processes.
4. The fresh-database ownership SQL and Compose init script overlap in creating the provisioner role, but only the Compose script is mounted for PostgreSQL first initialization. Running both on a fresh database would make the second unconditional bootstrap fail after roles/schema already exist.
5. Flyway V5 assumes role existence and does not create it. This is the correct separation of migration ownership and runtime-role provisioning, but the prerequisite must be satisfied before migration.
6. Restarting PostgreSQL or changing the init directory does not replay scripts on a non-empty volume. Deleting/recreating the volume would be destructive and is not a remediation recommendation.

## 9. Unresolved questions

- Was the provisioner role ever created and later manually dropped? Current state and history cannot establish that; no repository evidence indicates a drop.
- Does the value configured as `IDENTITY_SERVICE_PROVISIONER_PASSWORD` match the credential the Java service will receive as `IDENTITY_PROVISIONER_DATASOURCE_PASSWORD`? Secret values were intentionally not displayed or compared in this report.
- Are all other local passwords real and consistent with existing PostgreSQL role passwords? This audit did not expose or authenticate each service role.
- After role creation, will V5–V9 validate and migrate cleanly on this database? The live DB was not modified; this requires the separately approved migration operation.

## 10. Evidence provenance

Read-only database inspection was executed against the active Compose Postgres container using SELECT-only statements. The connection used the local Unix socket as `postgres`; `inet_server_addr()` and `inet_server_port()` therefore returned NULL, while server port configuration was 5432. Docker inspection confirmed the named volume, mount destinations, and container environment variable **names only**. Password values were not printed. No container was restarted and no DDL/DML was executed.
