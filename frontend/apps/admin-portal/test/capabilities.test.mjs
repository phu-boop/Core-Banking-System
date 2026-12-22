import test from "node:test";
import assert from "node:assert/strict";
import { adminCapabilities } from "../src/lib/capabilities.mjs";

test("admin navigation covers only documented capabilities", () => {
  assert.deepEqual(Object.keys(adminCapabilities).sort(), [
    "accounts",
    "audit",
    "branches",
    "operations",
    "roles",
    "users",
  ]);
  for (const capability of Object.values(adminCapabilities)) {
    assert.ok(capability.reason.length > 0);
    assert.ok(capability.requiredBackendWork.length > 0);
    assert.notEqual(capability.status, "IMPLEMENTED");
    assert.ok(capability.sections.length >= 2);
    assert.ok(capability.sections.every((section) => section.title && section.items.length > 0));
  }
});

test("admin provisioning and account mutation remain blocked", () => {
  assert.equal(adminCapabilities.roles.status, "BLOCKED");
  assert.equal(adminCapabilities.accounts.status, "BLOCKED");
  assert.equal(adminCapabilities.users.status, "PARTIALLY IMPLEMENTED");
});
