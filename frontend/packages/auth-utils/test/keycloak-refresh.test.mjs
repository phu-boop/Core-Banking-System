import assert from "node:assert/strict";
import test from "node:test";
import {
  getJwtExpiresAtMs,
  needsTokenRefresh,
  refreshKeycloakAccessToken,
} from "../src/keycloak-refresh.mjs";

function makeJwt(payload) {
  return [
    Buffer.from(JSON.stringify({ alg: "RS256", typ: "JWT" })).toString("base64url"),
    Buffer.from(JSON.stringify(payload)).toString("base64url"),
    "signature",
  ].join(".");
}

test("decodes JWT expiry in milliseconds and determines refresh window", () => {
  const token = makeJwt({ exp: 1_800_000_000 });
  assert.equal(getJwtExpiresAtMs(token), 1_800_000_000_000);
  assert.equal(getJwtExpiresAtMs("invalid"), null);

  assert.equal(needsTokenRefresh(1_800_000_000_000, 1_799_999_900_000, 60_000), false);
  assert.equal(needsTokenRefresh(1_800_000_000_000, 1_799_999_940_000, 60_000), true);
  assert.equal(needsTokenRefresh(null, 1_799_999_940_000, 60_000), false);
});

test("refreshes Keycloak access token using form-encoded refresh_token grant", async () => {
  const nextAccess = makeJwt({ exp: 1_800_000_300 });
  let capturedUrl = null;
  let capturedBody = null;
  const result = await refreshKeycloakAccessToken({
    issuer: "http://localhost:8180/realms/core-banking",
    clientId: "core-banking-teller",
    refreshToken: "old-refresh-secret",
    isProduction: false,
    nowMs: 1_800_000_000_000,
    fetchImpl: async (url, init) => {
      capturedUrl = url;
      capturedBody = init.body;
      return new Response(
        JSON.stringify({
          access_token: nextAccess,
          refresh_token: "new-refresh-secret",
          id_token: "new-id-token",
          expires_in: 300,
        }),
        { status: 200, headers: { "Content-Type": "application/json" } },
      );
    },
  });

  assert.equal(
    capturedUrl,
    "http://localhost:8180/realms/core-banking/protocol/openid-connect/token",
  );
  const params = new URLSearchParams(capturedBody);
  assert.equal(params.get("grant_type"), "refresh_token");
  assert.equal(params.get("client_id"), "core-banking-teller");
  assert.equal(params.get("refresh_token"), "old-refresh-secret");

  assert.deepEqual(result, {
    ok: true,
    accessToken: nextAccess,
    refreshToken: "new-refresh-secret",
    idToken: "new-id-token",
    expiresAtMs: 1_800_000_300_000,
  });
});

test("never leaks token in failed refresh or network error responses", async () => {
  const expiredResult = await refreshKeycloakAccessToken({
    issuer: "https://auth.example/realms/core-banking",
    clientId: "core-banking-admin",
    refreshToken: "sensitive-refresh-value",
    isProduction: true,
    fetchImpl: async () =>
      new Response(JSON.stringify({ error: "invalid_grant", error_description: "sensitive-refresh-value" }), {
        status: 400,
      }),
  });
  assert.deepEqual(expiredResult, { ok: false, error: "refresh_failed", status: 400 });
  assert.equal(JSON.stringify(expiredResult).includes("sensitive-refresh-value"), false);

  const timeoutResult = await refreshKeycloakAccessToken({
    issuer: "https://auth.example/realms/core-banking",
    clientId: "core-banking-admin",
    refreshToken: "sensitive-refresh-value",
    isProduction: true,
    fetchImpl: async () => {
      const error = new Error("Request timed out");
      error.name = "TimeoutError";
      throw error;
    },
  });
  assert.deepEqual(timeoutResult, { ok: false, error: "refresh_unavailable" });

  const insecureResult = await refreshKeycloakAccessToken({
    issuer: "http://localhost:8180/realms/core-banking",
    clientId: "core-banking-admin",
    refreshToken: "sensitive-refresh-value",
    isProduction: true,
    fetchImpl: async () => {
      throw new Error("should not be called");
    },
  });
  assert.deepEqual(insecureResult, { ok: false, error: "refresh_configuration_missing" });
});
