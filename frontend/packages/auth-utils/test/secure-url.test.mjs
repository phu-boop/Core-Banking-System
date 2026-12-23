import test from "node:test";
import assert from "node:assert/strict";
import { InvalidSecureUrlError, validateSecureUrl } from "../src/secure-url.mjs";

test("allows local HTTP only in development", () => {
  assert.equal(validateSecureUrl("http://localhost:3000", "AUTH_URL", false).origin, "http://localhost:3000");
  assert.throws(() => validateSecureUrl("http://localhost:3000", "AUTH_URL", true), InvalidSecureUrlError);
});

test("rejects credentials and URL query data", () => {
  assert.throws(() => validateSecureUrl("https://user:pass@example.com", "AUTH_URL", true), InvalidSecureUrlError);
  assert.throws(() => validateSecureUrl("https://example.com?token=hidden", "AUTH_URL", true), InvalidSecureUrlError);
});

test("does not hide malformed URL errors", () => {
  assert.throws(() => validateSecureUrl("not a URL", "AUTH_URL", false), TypeError);
});
