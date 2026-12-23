import test from "node:test";
import assert from "node:assert/strict";
import { adminNavigation } from "../src/lib/navigation.mjs";

test("admin navigation exposes approval and IAM operations routes", () => {
  const hrefs = adminNavigation.map((item) => item.href);
  assert.ok(hrefs.includes("/user-provisioning"));
  assert.ok(hrefs.includes("/user-provisioning/operations"));
  assert.equal(new Set(hrefs).size, hrefs.length);
  assert.ok(adminNavigation.every((item) => item.label.length > 0));
});
