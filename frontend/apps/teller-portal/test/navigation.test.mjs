import test from "node:test";
import assert from "node:assert/strict";
import { tellerNavigation } from "../src/lib/navigation.mjs";

test("teller navigation exposes the user-provisioning workflow without duplicate targets", () => {
  const hrefs = tellerNavigation.map((item) => item.href);
  assert.ok(hrefs.includes("/user-provisioning"));
  assert.equal(new Set(hrefs).size, hrefs.length);
  assert.ok(tellerNavigation.every((item) => item.label.length > 0));
});
