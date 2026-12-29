## Local Retail seed

Run commands from the repository root.

### Start prerequisites

1. Start local PostgreSQL and Keycloak with the `core-banking` realm.
2. Ensure Identity migrations and the Identity Provisioner database role are provisioned. See the [Identity Service database setup](./services/identity-service/README.md#database-ownership) and [Identity Provisioner local setup](./services/identity-provisioner/README.md#existing-realm-setup-no-reset).
3. In VS Code, run these tasks (each task loads its service-specific `.env`):
   - `Dev: Identity Service`
   - `Dev: Party Service`
   - `Dev: Account Service`
   - `Dev: Identity Provisioner`

The seed requires an active Identity mapping for the operator and a separate active mapping for the approver. The operator needs the `operator` client role and the approver needs `approver` in the `identity-provisioner-cli` client. Keycloak roles alone are insufficient: each user's token issuer and subject must match an `ACTIVE` row in `identity_schema.user_identity`. The Identity Service has no API to create mappings; use the approved privileged identity-provisioning process. Each CLI command starts a new device authorization flow: sign in as the approver for `approve`, and as the operator for `prepare`, `apply`, and `complete`.

### Build the CLI

```sh
./mvnw -f tools/identity-provisioner-cli/pom.xml package
```

### Prepare the seed

Choose an idempotency key for the first attempt. After resolving the reported cause, retry a partial run with the **same key and same request details**; do not make a new run to bypass the error.

```sh
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar \
  --issuer http://localhost:8180/realms/core-banking \
  retail-seed prepare \
  --idempotency-key DEMO-CUST-001-local-01 \
  --reason "Prepare local UI customer" \
  --ticket-reference LOCAL-SEED-1001
```

Copy `runId`, `roleRequestId`, and `rolePayloadHash` from the response. Inspect a run with:

```sh
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar \
  --issuer http://localhost:8180/realms/core-banking \
  retail-seed status RUN_ID
```

### Approve and apply the role request

Approve using a different, actively mapped person with the `approver` role:

```sh
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar \
  --issuer http://localhost:8180/realms/core-banking \
  approve ROLE_REQUEST_ID ROLE_PAYLOAD_HASH
```

Then apply using the original operator:

```sh
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar \
  --issuer http://localhost:8180/realms/core-banking \
  apply ROLE_REQUEST_ID ROLE_PAYLOAD_HASH
```

### Complete the seed

After apply returns `COMPLETED`, run complete as an active operator:

```sh
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar \
  --issuer http://localhost:8180/realms/core-banking \
  retail-seed complete RUN_ID
```hen; first sign-in requires changing the temporary password. Do not start another seed run after completion.


```cd /home/phudev/Developer/projects/Core-Banking-System

set -a
. ./deploy/local/.env.example
set +a


The seed is ready only when this command returns `COMPLETED`. The Keycloak user remains disabled until then; first sign-in requires changing the temporary password. Do not start another seed run after completion.


```cd /home/phudev/Developer/projects/Core-Banking-System

set -a
. ./deploy/local/.env.example
set +a

export TRANSFER_DATASOURCE_USERNAME=transfer_service_app
export TRANSFER_DATASOURCE_PASSWORD=replace-with-transfer-app-password
export SPRING_FLYWAY_ENABLED=true
export SPRING_FLYWAY_USER=transfer_service_migrator
export SPRING_FLYWAY_PASSWORD=replace-with-transfer-migrator-password
export SPRING_FLYWAY_DEFAULT_SCHEMA=transfer_schema
export KEYCLOAK_ISSUER_URI=http://localhost:8180/realms/core-banking
export SERVER_PORT=0

./mvnw -pl services/transfer-service \
  -Dspring-boot.run.workingDirectory="$PWD" \
  spring-boot:run
```
