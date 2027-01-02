# Identity Provisioner PostgreSQL Role Remediation Plan

**Status:** PLANNED. The source document states that no remediation had been executed at authoring; current execution status is UNVERIFIED. This document does not authorize applying the SQL or running Flyway.

## 1. Confirmed problem statement

The active local PostgreSQL 17.12 database `core_banking` has schema `identity_schema`, with successful Flyway versions V1–V4. `identity_service_provisioner` is absent. Flyway V5 grants privileges to that role, so migration V5 fails with SQLSTATE `42704` before the later Provisioner schema is available.

The PostgreSQL data volume was created 2026-11-23. The role-creation stanza was added to the Compose init script on 2026-11-30. PostgreSQL logs show that the existing volume causes init scripts to be skipped. This is why the role was not provisioned automatically in this database.

## 2. Root cause and contributing factors

- **Root cause:** role creation was added to a first-initialization script after this persistent data volume already existed. Existing volumes do not replay `/docker-entrypoint-initdb.d`.
- **Contributing factor:** V5 correctly assumes the provisioner role was created before schema migrations; the role is not created by V5.
- **Contributing factor:** Compose readiness checks only PostgreSQL availability, not application-role existence.
- **Configuration seam:** PostgreSQL bootstrap consumes `IDENTITY_SERVICE_PROVISIONER_PASSWORD`; Java runtime consumes `IDENTITY_PROVISIONER_DATASOURCE_PASSWORD`. The same intended secret must be supplied to each process under its own name.

Evidence and exact paths are in the [audit report](../../reports/archive/IDENTITY_PROVISIONER_ROLE_AUDIT.md).

## 3. Remediation options

- [ ] **Recommended — create only the missing restricted login on the existing database, then grant schema `USAGE`.** Execute as the approved local database administrator using the configured provisioner password from the running PostgreSQL container environment. This is targeted, does not recreate or reset anything, and leaves table privileges to V5–V9.
- [ ] **Not recommended — rerun the entire Compose init script.** It loops over every service, requires all role secrets, applies schema ACL changes and changes Keycloak database ownership; it is broader than the missing role repair and does not reconcile existing role passwords.
- [ ] **Not recommended — run `identity-service-ownership.sql` against this database.** It unconditionally creates roles and schema, so it is a fresh-database bootstrap and will conflict with existing objects.
- [ ] **Prohibited — delete/recreate the PostgreSQL volume or edit Flyway history.** Neither is needed and both risk data loss or migration-state corruption.

## 4. Safest remediation for the existing PostgreSQL volume

Use the Compose PostgreSQL container's already-configured `IDENTITY_SERVICE_PROVISIONER_PASSWORD` as the role's credential, without printing it. Run the following only after confirming the target database and that the running container environment contains the intended current local credential. The psql `\getenv` command reads that value without echoing it; `format(... %L ...)` quotes the SQL password literal.

The role-create statement is conditional for repeat safety. It intentionally does not alter an already-existing role or rotate its password. The live audit found it absent; if that changes before execution, stop and inspect the role rather than silently altering credentials.

```bash
docker compose --env-file deploy/local/.env \
  -f deploy/local/docker-compose.yml \
  exec -T postgres \
  psql --username postgres --dbname core_banking --set ON_ERROR_STOP=1 <<'SQL'
\getenv provisioner_password IDENTITY_SERVICE_PROVISIONER_PASSWORD
SELECT format(
    'CREATE ROLE identity_service_provisioner LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS PASSWORD %L',
    :'provisioner_password'
)
WHERE NOT EXISTS (
    SELECT 1 FROM pg_roles WHERE rolname = 'identity_service_provisioner'
) \gexec
GRANT USAGE ON SCHEMA identity_schema TO identity_service_provisioner;
SQL
```

Do not run the command if the target is not the expected local `core_banking` database, if the environment value is missing/placeholder, or if the operator cannot establish that the credential will be made available to the Provisioner runtime. Do not copy secret values into shell history, reports, chat, or logs.

## 5. Exact execution sequence

Every item below is a proposed operator action; none has been executed.

- [ ] Confirm backup/restore readiness and verify the target is the existing local PostgreSQL 17.12 `core_banking` database. Do not run any ownership bootstrap or reset the volume.
- [ ] Confirm the running Postgres container provides a real, intended `IDENTITY_SERVICE_PROVISIONER_PASSWORD` value without displaying it.
- [ ] Run the targeted conditional role creation and schema `USAGE` grant above as the local PostgreSQL administrator. Do not grant superuser, database creation, role creation, schema ownership, or broad table privileges.
- [ ] Verify the role attributes and schema `USAGE` with the read-only SQL in Section 6. At this stage, table grants from V5–V9 are not expected because those migrations remain pending.
- [ ] Supply the same intended credential to the Java Provisioner process as `IDENTITY_PROVISIONER_DATASOURCE_PASSWORD`; verify `IDENTITY_PROVISIONER_DATASOURCE_USERNAME=identity_service_provisioner` or rely on its documented default. Do not add a credential to source control.
- [ ] Run Flyway `validate` and `info` using `identity_service_migrator`; stop unless V1–V4 are successful and V5–V9 are pending, with no checksum or validation errors.
- [ ] After review of `flyway:info`, run Flyway `migrate` using only the Identity Service migration runner and the `identity_service_migrator` account.
- [ ] Re-run `flyway:info` and the read-only validation SQL; confirm versions through V9 and expected role/table privileges.
- [ ] Start/restart only the Java Identity Provisioner process after migration; verify its readiness and a read-only health check. Do not restart or recreate PostgreSQL as part of this repair.

## 6. Validation SQL

Run these as read-only statements against the intended database. The live inspection used a local Unix socket (`inet_server_addr()` and `inet_server_port()` were NULL), with server port configured as 5432.

```sql
SELECT
    current_database(),
    current_user,
    inet_server_addr(),
    inet_server_port(),
    current_setting('port');

SELECT
    rolname,
    rolcanlogin,
    rolsuper,
    rolcreatedb,
    rolcreaterole,
    rolinherit,
    rolreplication,
    rolbypassrls
FROM pg_roles
WHERE rolname = 'identity_service_provisioner';

SELECT
    has_schema_privilege(
        'identity_service_provisioner',
        'identity_schema',
        'USAGE'
    ) AS has_identity_schema_usage;

SELECT
    version,
    description,
    success
FROM identity_schema.flyway_schema_history
ORDER BY installed_rank;

SELECT
    grantee,
    table_schema,
    table_name,
    privilege_type
FROM information_schema.role_table_grants
WHERE grantee = 'identity_service_provisioner'
ORDER BY table_name, privilege_type;

SELECT to_regclass('identity_schema.retail_seed_run') AS retail_seed_run_table;
```

Expected post-migration properties: role exists, can login, is not superuser/createdb/createrole/replication/RLS bypass; schema `USAGE` is true; history is successful through V9; `retail_seed_run` resolves. Expected role table grants are limited to the objects listed in Section 7; no sequence grants are expected.

## 7. Flyway validation and migration sequence

The Identity Service Flyway Maven plugin is configured for `identity_schema` and `services/identity-service/src/main/resources/db/migration`. Application startup Flyway remains disabled. The migration role is `identity_service_migrator`, not the Provisioner runtime role.

From the repository root, provide the database URL and migrator password to the Maven process without embedding the secret in a command argument:

```bash
export IDENTITY_DATASOURCE_URL='jdbc:postgresql://localhost:5432/core_banking'
read -r -s -p 'Identity migrator password: ' IDENTITY_SERVICE_MIGRATOR_PASSWORD
printf '\n'
export IDENTITY_SERVICE_MIGRATOR_PASSWORD
./mvnw -f services/identity-service/pom.xml flyway:validate
./mvnw -f services/identity-service/pom.xml flyway:info
```

Review the output before proceeding. Only if the target is correct, V1–V4 are successful, V5–V9 are pending, and validation has no errors:

```bash
./mvnw -f services/identity-service/pom.xml flyway:migrate
./mvnw -f services/identity-service/pom.xml flyway:info
```

Do not run `flyway:repair`, modify the history table, edit existing migrations, or run Flyway as `identity_service_provisioner`.

## 8. Runtime verification

- [ ] Confirm the Provisioner process receives the same role password as `IDENTITY_PROVISIONER_DATASOURCE_PASSWORD`, without printing it.
- [ ] Confirm datasource username is `identity_service_provisioner`, URL targets the same local `core_banking` database, and application Flyway remains disabled.
- [ ] Check `http://localhost:8084/actuator/health/readiness` returns HTTP 200 / `UP`.
- [ ] Check the Provisioner log reports successful database connection and no authorization, missing-relation, or permission-denied errors. Redact secrets and tokens before sharing logs.
- [ ] Verify application-specific table grants with the read-only query above; ensure there are no grants to unrelated schemas or sequences.
- [ ] Only after database readiness and role authorization are verified, retry the normal Retail Seed Prepare workflow using its existing idempotency key. Do not reset Realm or database.

## 9. Rollback considerations

- Creating the missing restricted role and granting schema `USAGE` is additive. If a later migration fails, stop and inspect Flyway history and migration logs; do not drop the role or edit history.
- PostgreSQL DDL migrations are transactional where supported. Confirm whether the failed migration left any objects before retrying; the current live database inspection found V1–V4 only and no `retail_seed_run`.
- If runtime verification fails after successful migration, keep the schema and role intact while diagnosing the connection credential or grants. Do not reverse V5–V9 simply to disable the workload.
- A role drop/recreation or password rotation can break runtime connectivity and is not part of this plan. Coordinate any later credential rotation as a separate approved operation.
- Never remove the PostgreSQL volume as a rollback strategy.

## 10. Risks and safeguards

- **Wrong target risk:** re-check `current_database()`, host/port and Compose project before any write. The target must be the intended local database.
- **Credential mismatch:** the server init variable and application datasource variable have different names; deliberately deliver the same secret to both processes.
- **Privilege creep:** do not reuse the migrator or superuser as the application role. The runtime role requires only schema `USAGE` and migration-granted table privileges; no sequences or direct function grants are required by the inspected application/migrations.
- **Initialization misunderstanding:** mounting an init script does not execute it against an existing volume. Do not restart expecting this to repair the role.
- **Broad bootstrap risk:** do not rerun the entire multi-service init script or the unconditional identity ownership bootstrap as a targeted repair.
- **Migration integrity:** use `flyway:validate` and inspect `flyway:info` before migration; preserve immutable migration files and Flyway history.
- **Audit scope:** this plan does not create a role, grant privileges, migrate schema, alter passwords, change Compose, or restart/recreate containers.
