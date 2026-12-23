import test from "node:test";
import assert from "node:assert/strict";
import { tellerCapabilities } from "../src/lib/capabilities.mjs";

test("teller navigation is explicit and each workflow has a backend prerequisite", () => {
  assert.deepEqual(Object.keys(tellerCapabilities).sort(), [
    "accounts",
    "cash/deposit",
    "cash/withdrawal",
    "customers",
    "history",
    "receipts",
  ]);
  for (const capability of Object.values(tellerCapabilities)) {
    assert.ok(capability.reason.length > 0);
    assert.ok(capability.requiredBackendWork.length > 0);
    assert.ok(capability.status.length > 0);
    assert.ok(capability.sections.length >= 2);
    assert.ok(capability.sections.every((section) => section.title && section.items.length > 0));
  }
});

test("financial operations remain blocked until their backend contracts exist", () => {
  assert.match(tellerCapabilities["cash/deposit"].reason, /Chưa có API cash deposit/);
  assert.match(tellerCapabilities["cash/withdrawal"].reason, /Chưa có API cash withdrawal/);
});
