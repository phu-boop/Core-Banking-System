import assert from "node:assert/strict";
import test from "node:test";
import { getSafeJwtDiagnostics, logDevJwtDiagnostics } from "../src/jwt-diagnostics.mjs";

function makeJwt(payload) {
  return [
    Buffer.from(JSON.stringify({ alg: "RS256", typ: "JWT" })).toString("base64url"),
    Buffer.from(JSON.stringify(payload)).toString("base64url"),
    "signature",
  ].join(".");
}

test("exposes only non-sensitive JWT claims and never raw token or PII", () => {
  const token = makeJwt({
    iss: "http://localhost:8180/realms/core-banking",
    aud: ["account-service", "identity-service"],
    azp: "core-banking-teller",
    exp: 1_800_000_000,
    sub: "private-subject",
    email: "private@example.test",
  });

  const result = getSafeJwtDiagnostics(token, 1_799_000_000_000);
  assert.deepEqual(result, {
    issuer: "http://localhost:8180/realms/core-banking",
    audience: ["account-service", "identity-service"],
    azp: "core-banking-teller",
    expiresAt: 1_800_000_000,
    isExpired: false,
  });
  const serialized = JSON.stringify(result);
  assert.equal(serialized.includes(token), false);
  assert.equal(serialized.includes("private-subject"), false);
  assert.equal(serialized.includes("private@example.test"), false);
});

test("flags expired tokens and returns null for malformed JWTs", () => {
  const expired = makeJwt({ iss: "https://issuer.example", exp: 1_700_000_000 });
  assert.equal(getSafeJwtDiagnostics(expired, 1_800_000_000_000)?.isExpired, true);
  assert.equal(getSafeJwtDiagnostics("not-a-jwt"), null);
  assert.equal(getSafeJwtDiagnostics(undefined), null);
});

test("does not log outside development mode", () => {
  const prev = process.env.NODE_ENV;
  const calls = [];
  const origInfo = console.info;
  console.info = (...args) => calls.push(args);
  try {
    process.env.NODE_ENV = "production";
    logDevJwtDiagnostics("teller-portal", makeJwt({ iss: "https://issuer.example" }));
    assert.equal(calls.length, 0);

    process.env.NODE_ENV = "development";
    logDevJwtDiagnostics("teller-portal", makeJwt({ iss: "https://issuer.example", azp: "core-banking-teller" }));
    assert.equal(calls.length, 1);
    assert.ok(calls[0][0].startsWith("[teller-portal] token diagnostics "));
    assert.equal(JSON.parse(calls[0][0].replace("[teller-portal] token diagnostics ", "")).azp, "core-banking-teller");
  } finally {
    console.info = origInfo;
    process.env.NODE_ENV = prev;
  }
});
