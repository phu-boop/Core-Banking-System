# Identity Provisioner CLI

The CLI calls the private [Identity Provisioner API](../../services/identity-provisioner/README.md). It uses the approved public client `identity-provisioner-cli` and OAuth 2.0 Device Authorization Grant: the operator authenticates in a browser using a displayed verification URL and user code. The CLI has no client secret, stores no access or refresh token, and does not print tokens. It obtains a fresh access token for each command.

The Keycloak issuer and provisioner API must use HTTPS. HTTP is accepted only for loopback development URLs. Do not pass tokens on the command line or store them in request files. A separate realm administrator assigns the `operator` and `approver` client roles to individual human accounts; the CLI cannot grant itself those roles.

## Build and configuration

From the repository root:

```sh
./mvnw -f tools/identity-provisioner-cli/pom.xml package
```

Set `KEYCLOAK_ISSUER_URI` to the realm issuer (for the local realm: `http://localhost:8180/realms/core-banking`). `IDENTITY_PROVISIONER_API_URL` defaults to `http://localhost:8084`; `IDENTITY_PROVISIONER_CLI_CLIENT_ID` defaults to `identity-provisioner-cli`. Equivalent `--issuer`, `--api-url`, and `--client-id` options are available before the subcommand. The device code is valid only for the lifetime returned by Keycloak.

The checked-in local realm import configures the public device-flow client using Keycloak's `oauth2.device.authorization.grant.enabled` client attribute, its audience mapper, and the two client roles. Keycloak realm import does not update an already-imported realm. For an existing local realm, update the existing client through the Admin Console or Admin REST API: read its current representation, set that one attribute to `"true"`, and update the same client while preserving its existing attributes, protocol mappers, roles, and flow flags. Do not reset the realm or database. This does not authorize or configure a production realm.

To verify Device Authorization Grant against the running local Keycloak, run:

```sh
./deploy/local/keycloak/verify-device-grant.sh
```

The check requests a device code and verifies Keycloak returns the expected response, but never prints the device code or user code. The temporary device authorization expires according to the realm configuration. Set `KEYCLOAK_ISSUER_URI` or `IDENTITY_PROVISIONER_CLI_CLIENT_ID` to override the local defaults.

Run the packaged CLI:

```sh
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar --help
```

Each command prints the verification URL and one-time user code, then waits for the operator to authorize in a browser. The access token remains in process memory and is used only for that command.

## Commands

Create a JSON request file for assignment:

```json
{
  "action": "ASSIGN_ROLE",
  "targetUserId": "8ca8ba25-46ee-44f4-9a7e-c88ed8cffcd7",
  "roleVersionId": "10000000-0000-4000-8000-000000000001",
  "scopeType": "SELF",
  "scopeId": "a0af8908-2381-47a4-b18f-f01cfe21c968",
  "validFrom": "2026-11-30T00:00:00Z",
  "expiresAt": null,
  "assignmentId": null,
  "reason": "Approved access",
  "ticketReference": "CHG-4001"
}
```

Preview and submit the same JSON payload:

```sh
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar dry-run assignment.json
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar submit assignment.json --idempotency-key CHG-4001-assignment
```

`scopeType` may be `SELF`, `ACCOUNT`, or `BRANCH`. For `SELF`, `scopeId` must match the
target user's mapped Party ID. For `ACCOUNT` and `BRANCH`, use the canonical resource UUID.
The Provisioner checks the UUID format but not resource ownership or existence; the separate
approver must confirm the scope against the relevant service before approving.

For the local retail transfer roles after Identity migration V10:

- `RETAIL_CUSTOMER` v2 (`10000000-0000-4000-8000-00000000000b`): `SELF`, grants
  `transfer:submit` and `account:read`.
- `RETAIL_CUSTOMER` v1 (`10000000-0000-4000-8000-000000000001`): `ACCOUNT`, grants
  `account:read` for that account UUID.
- `RETAIL_CUSTOMER` v3 (`10000000-0000-4000-8000-00000000000c`): `BRANCH`, grants
  `branch:read` for that branch UUID.

Copy the returned `requestId` and `payloadHash` into the approval and application steps. Use a different operator for approval:

```sh
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar approve REQUEST_ID PAYLOAD_HASH
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar apply REQUEST_ID PAYLOAD_HASH
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar get REQUEST_ID
```

For the approved local Retail seed, the feature must first be enabled and configured as described in the [Provisioner setup](../../services/identity-provisioner/README.md#existing-realm-setup-no-reset). Prepare uses only the fixed `DEMO-CUST-001` fixture:

```sh
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar retail-seed prepare \
  --idempotency-key DEMO-CUST-001-local-01 \
  --reason "Prepare local UI customer" \
  --ticket-reference LOCAL-SEED-1001
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar retail-seed status RUN_ID
```

Approve and apply the returned `roleRequestId` with the distinct approver using the existing `approve` and `apply` commands and `rolePayloadHash`. Then run:

```sh
java -jar tools/identity-provisioner-cli/target/identity-provisioner-cli.jar retail-seed complete RUN_ID
```

The user remains disabled until `complete` verifies the Party, Account, Identity mapping and active Role Assignment. It then enables login while retaining Keycloak's `UPDATE_PASSWORD` action; the user must replace the temporary password at first sign-in. Reuse the same idempotency key to resume a partial run.

For local transfer-UI testing, create the fixed second `PAYMENT`/`VND` account only after the Retail seed is `COMPLETED`. The command re-verifies the original Party, primary account and active assignment, then calls the Account owner API with a stable run-scoped idempotency key. It creates account number `DEMO-ACC-CUST-002`; it does not accept a caller-supplied Party or account number.

```sh
./mvnw -f tools/identity-provisioner-cli/pom.xml package
SEED_TARGET_ENVIRONMENT=local ./deploy/local/seed-retail-transfer-test.sh RUN_ID
```

The script refuses non-local target values and the provisioner itself also requires its local-only configuration. The command uses the operator Device Authorization flow. A successful account seed does not authorize or submit a transfer; the customer must still have the appropriate `account:read SELF` and transfer/branch grants. The account is created through Account Service and is not automatically removed.

Before running the script, rebuild/restart the updated Account Service and Identity Provisioner with their local-only seed settings enabled. The script does not start services or change their configuration.

For revocation, the request file uses `action: "REVOKE_ASSIGNMENT"`, `targetUserId`, `assignmentId`, `reason`, and `ticketReference`. The API remains authoritative for validation and authorization. CLI errors include the HTTP status and structured API error code/message when available; bearer tokens and raw error payloads are not printed.

## Limitations

Role Assignment/revocation is limited to `SELF` scope. The fixed local Retail seed workflow is the only supported account/mapping operation; the CLI does not accept arbitrary users, Parties, account numbers, credentials or URLs. The API requires active mapped operators and approvers, a distinct approver, and hash-bound approval. It does not configure or deploy the API and must not be used as evidence of production readiness.

Run tests with:

```sh
./mvnw -f tools/identity-provisioner-cli/pom.xml test
```
