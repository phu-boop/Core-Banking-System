import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const realmUrl = new URL("../../deploy/local/keycloak/realm-core-banking.json", import.meta.url);
const realm = JSON.parse(await readFile(realmUrl, "utf8"));

test("web client uses authorization code with PKCE and an exact local callback", () => {
  const client = realm.clients.find((item) => item.clientId === "core-banking-web");

  assert.ok(client);
  assert.equal(client.publicClient, true);
  assert.equal(client.protocol, "openid-connect");
  assert.equal(client.standardFlowEnabled, true);
  assert.equal(client.directAccessGrantsEnabled, false);
  assert.equal(client.attributes["pkce.code.challenge.method"], "S256");
  assert.equal(client.attributes["post.logout.redirect.uris"], "http://localhost:3000/login");
  assert.deepEqual(client.redirectUris, [
    "http://localhost:3000/api/auth/callback/keycloak",
    "http://localhost:3000/login",
    "http://localhost:3000/*",
  ]);
  assert.deepEqual(client.webOrigins, ["http://localhost:3000"]);
});

test("web client access tokens include Identity, Account, Transfer, Notification and Payment audiences", () => {
  const client = realm.clients.find((item) => item.clientId === "core-banking-web");
  const audienceMappers = client?.protocolMappers.filter(
    (mapper) => mapper.protocolMapper === "oidc-audience-mapper",
  );

  assert.deepEqual(
    audienceMappers?.map((mapper) => mapper.config["included.client.audience"]).sort(),
    ["account-service", "identity-service", "notification-service", "payment-service", "transfer-service"],
  );
  assert.ok(audienceMappers?.every((mapper) => mapper.config["access.token.claim"] === "true"));
  assert.ok(audienceMappers?.every((mapper) => mapper.config["id.token.claim"] === "false"));
});

test("provisioner CLI is a public device-flow client with its dedicated audience and roles", () => {
  const client = realm.clients.find((item) => item.clientId === "identity-provisioner-cli");
  const audienceMapper = client?.protocolMappers.find(
    (mapper) => mapper.protocolMapper === "oidc-audience-mapper",
  );
  const clientRoles = realm.roles.client["identity-provisioner-cli"].map((role) => role.name).sort();

  assert.ok(client);
  assert.equal(client.publicClient, true);
  assert.equal(client.serviceAccountsEnabled, false);
  assert.equal(client.standardFlowEnabled, false);
  assert.equal(client.directAccessGrantsEnabled, false);
  assert.equal(client.implicitFlowEnabled, false);
  assert.equal(client.attributes["oauth2.device.authorization.grant.enabled"], "true");
  assert.equal(audienceMapper?.config["included.client.audience"], "identity-provisioner");
  assert.equal(audienceMapper?.config["access.token.claim"], "true");
  assert.equal(audienceMapper?.config["id.token.claim"], "false");
  assert.deepEqual(clientRoles, ["approver", "operator"]);
});

test("the web client has a separate role for the Party-scoped user directory", () => {
  const client = realm.clients.find((item) => item.clientId === "core-banking-web");
  const clientRoles = realm.roles.client["core-banking-web"].map((role) => role.name);

  assert.ok(client);
  assert.ok(client.protocolMappers.some(
    (mapper) =>
      mapper.protocolMapper === "oidc-audience-mapper" &&
      mapper.config["included.client.audience"] === "identity-service",
  ));
  assert.deepEqual(clientRoles, ["user-directory-reader"]);
});

test("teller and admin portal clients use PKCE and include Account, Identity and Provisioner audiences", () => {
  for (const [clientId, port] of [
    ["core-banking-teller", "3002"],
    ["core-banking-admin", "3001"],
  ]) {
    const client = realm.clients.find((item) => item.clientId === clientId);
    assert.ok(client, `missing client ${clientId}`);
    assert.equal(client.publicClient, true);
    assert.equal(client.standardFlowEnabled, true);
    assert.equal(client.directAccessGrantsEnabled, false);
    assert.equal(client.attributes["pkce.code.challenge.method"], "S256");
    assert.equal(client.attributes["post.logout.redirect.uris"], `http://localhost:${port}/login`);
    assert.deepEqual(client.webOrigins, [`http://localhost:${port}`]);

    const audiences = client.protocolMappers
      .filter((mapper) => mapper.protocolMapper === "oidc-audience-mapper")
      .map((mapper) => mapper.config["included.client.audience"])
      .sort();
    const expectedAudiences = clientId === "core-banking-admin"
      ? [
          "account-service",
          "corporate-service",
          "identity-provisioner",
          "identity-service",
          "party-service",
          "payment-service",
        ]
      : [
          "account-service",
          "identity-provisioner",
          "identity-service",
          "party-service",
        ];
    assert.deepEqual(audiences, expectedAudiences);
  }
});

test("account-service-branch-reader service account has branch-service audience and reader role", () => {
  const client = realm.clients.find((item) => item.clientId === "account-service-branch-reader");
  assert.ok(client);
  assert.equal(client.publicClient, false);
  assert.equal(client.serviceAccountsEnabled, true);
  assert.ok(client.protocolMappers.some(
    (mapper) =>
      mapper.protocolMapper === "oidc-audience-mapper" &&
      mapper.config["included.client.audience"] === "branch-service" &&
      mapper.config["access.token.claim"] === "true",
  ));
  assert.deepEqual(
    realm.roles.client["branch-service"]?.map((role) => role.name),
    ["branch-reference-reader"],
  );
  const serviceAccount = realm.users?.find(
    (user) => user.serviceAccountClientId === "account-service-branch-reader",
  );
  assert.deepEqual(serviceAccount?.clientRoles?.["branch-service"], ["branch-reference-reader"]);
});
