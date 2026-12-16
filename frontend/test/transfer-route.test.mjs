import assert from "node:assert/strict";
import test from "node:test";
import {
  getSafeJwtDiagnostics,
  isAllowedTransferOrigin,
  transferResultResponse,
} from "../src/lib/transfer-route-core.mjs";

test("JWT diagnostics expose only issuer, audience, and expiry claims", () => {
  const accessToken = [
    Buffer.from("{}").toString("base64url"),
    Buffer.from(JSON.stringify({
      iss: "https://issuer.example",
      aud: ["account-service", "transfer-service"],
      exp: 1_800_000_000,
      sub: "private-user-id",
      email: "private@example.test",
    })).toString("base64url"),
    "signature",
  ].join(".");

  const diagnostics = getSafeJwtDiagnostics(accessToken);

  assert.deepEqual(diagnostics, {
    issuer: "https://issuer.example",
    audience: ["account-service", "transfer-service"],
    expiresAt: 1_800_000_000,
  });
  assert.equal(JSON.stringify(diagnostics).includes(accessToken), false);
  assert.equal(JSON.stringify(diagnostics).includes("private-user-id"), false);
  assert.equal(JSON.stringify(diagnostics).includes("private@example.test"), false);
});

test("JWT diagnostics return null for malformed tokens", () => {
  assert.equal(getSafeJwtDiagnostics("not-a-jwt"), null);
});

test("only accepts same-origin transfer mutations", () => {
  assert.equal(isAllowedTransferOrigin("http://localhost:3000", "http://localhost:3000"), true);
  assert.equal(isAllowedTransferOrigin("https://bank.example", "https://bank.example/"), true);
  assert.equal(isAllowedTransferOrigin("https://evil.example", "https://bank.example"), false);
  assert.equal(isAllowedTransferOrigin(null, "https://bank.example"), false);
  assert.equal(isAllowedTransferOrigin("bad-url", "https://bank.example"), false);
});

test("maps normalized transfer outcomes to safe same-origin response bodies", () => {
  assert.deepEqual(
    transferResultResponse({ status: "ok", transfer: { status: "SETTLED" } }),
    { status: 200, body: { transfer: { status: "SETTLED" } } },
  );
  assert.deepEqual(
    transferResultResponse({ status: "insufficient-funds" }),
    { status: 422, body: { error: "insufficient_funds" } },
  );
  assert.deepEqual(
    transferResultResponse({ status: "unavailable" }),
    { status: 503, body: { error: "unavailable" } },
  );
  assert.deepEqual(
    transferResultResponse({ status: "configuration-missing" }),
    { status: 503, body: { error: "configuration_missing" } },
  );
});
