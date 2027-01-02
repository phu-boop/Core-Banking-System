import test from "node:test";
import assert from "node:assert/strict";
import { tellerCapabilities } from "../src/lib/capabilities.mjs";

test("teller navigation is explicit and each capability carries structured metadata", () => {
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

test("teller cash and lookup workflows are marked implemented", () => {
  assert.equal(tellerCapabilities.customers.status, "IMPLEMENTED");
  assert.equal(tellerCapabilities.accounts.status, "IMPLEMENTED");
  assert.equal(tellerCapabilities["cash/deposit"].status, "IMPLEMENTED");
  assert.equal(tellerCapabilities["cash/withdrawal"].status, "IMPLEMENTED");
  assert.equal(tellerCapabilities.receipts.status, "IMPLEMENTED");
  assert.equal(tellerCapabilities.history.status, "IMPLEMENTED");
});
