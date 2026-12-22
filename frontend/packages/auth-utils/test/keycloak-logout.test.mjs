import test from "node:test";
import assert from "node:assert/strict";
import { createKeycloakLogoutUrl, isKeycloakLogoutUrl } from "../src/keycloak-logout.mjs";

const options = {
  issuer: "https://identity.example/realms/banking",
  clientId: "core-banking-web",
  postLogoutRedirectUri: "https://internet.example/login",
};

test("builds a Keycloak logout URL and safely encodes the ID token", () => {
  const value = createKeycloakLogoutUrl({ ...options, idToken: "token.with+reserved/chars" });
  const url = new URL(value);
  assert.equal(url.searchParams.get("id_token_hint"), "token.with+reserved/chars");
  assert.equal(isKeycloakLogoutUrl(value, options), true);
});

test("does not treat a different logout destination as valid", () => {
  const value = createKeycloakLogoutUrl({ ...options, idToken: "id-token" });
  assert.equal(isKeycloakLogoutUrl(value, { ...options, postLogoutRedirectUri: "https://attacker.example/" }), false);
});
