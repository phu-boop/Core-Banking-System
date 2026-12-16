import assert from "node:assert/strict";
import test from "node:test";
import {
  createKeycloakLogoutUrl,
  isKeycloakLogoutUrl,
} from "../src/lib/keycloak-logout.mjs";

const issuer = "http://localhost:8180/realms/core-banking";
const clientId = "core-banking-web";
const postLogoutRedirectUri = "http://localhost:3000/login";

test("builds a Keycloak end-session URL with the ID token and exact return URI", () => {
  const logoutUrl = new URL(createKeycloakLogoutUrl({
    issuer,
    clientId,
    idToken: "id-token-value",
    postLogoutRedirectUri,
  }));

  assert.equal(
    logoutUrl.origin + logoutUrl.pathname,
    `${issuer}/protocol/openid-connect/logout`,
  );
  assert.equal(logoutUrl.searchParams.get("client_id"), clientId);
  assert.equal(logoutUrl.searchParams.get("id_token_hint"), "id-token-value");
  assert.equal(
    logoutUrl.searchParams.get("post_logout_redirect_uri"),
    postLogoutRedirectUri,
  );
  assert.equal(
    isKeycloakLogoutUrl(logoutUrl.toString(), {
      issuer,
      clientId,
      postLogoutRedirectUri,
    }),
    true,
  );
});

test("rejects untrusted logout and return URLs", () => {
  const logoutUrl = new URL(createKeycloakLogoutUrl({
    issuer,
    clientId,
    postLogoutRedirectUri,
  }));
  logoutUrl.searchParams.set("post_logout_redirect_uri", "https://attacker.example/");

  assert.equal(
    isKeycloakLogoutUrl(logoutUrl.toString(), {
      issuer,
      clientId,
      postLogoutRedirectUri,
    }),
    false,
  );
  assert.equal(
    isKeycloakLogoutUrl("https://attacker.example/logout", {
      issuer,
      clientId,
      postLogoutRedirectUri,
    }),
    false,
  );
});
