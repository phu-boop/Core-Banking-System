import assert from "node:assert/strict";
import test from "node:test";
import {
  channelDeniedCopy,
  evaluateChannelAccess,
  verifyChannelAccess,
} from "../src/channel-access.mjs";

function fakeJwt(payload) {
  const header = Buffer.from(JSON.stringify({ alg: "none" })).toString("base64url");
  const body = Buffer.from(JSON.stringify(payload)).toString("base64url");
  return `${header}.${body}.sig`;
}

const TELLER_GRANTS = [
  { permission: "user-provisioning:request", scopeType: "BRANCH", scopeId: "branch-1" },
  { permission: "user-provisioning:read", scopeType: "BRANCH", scopeId: "branch-1" },
  { permission: "account-opening:request", scopeType: "BRANCH", scopeId: "branch-1" },
  { permission: "branch:read", scopeType: "BRANCH", scopeId: "branch-1" },
];

const MANAGER_GRANTS = [
  { permission: "user-provisioning:approve", scopeType: "BRANCH", scopeId: "branch-1" },
  { permission: "user-provisioning:read", scopeType: "BRANCH", scopeId: "branch-1" },
  { permission: "account-opening:approve", scopeType: "BRANCH", scopeId: "branch-1" },
  { permission: "branch:read", scopeType: "BRANCH", scopeId: "branch-1" },
];

const CUSTOMER_GRANTS = [
  { permission: "account:read", scopeType: "SELF", scopeId: "party-1" },
  { permission: "account:read", scopeType: "ACCOUNT", scopeId: "acc-1" },
  { permission: "branch:read", scopeType: "BRANCH", scopeId: "branch-1" },
];

test("teller portal allows only branch teller makers and blocks managers and customers", () => {
  assert.deepEqual(evaluateChannelAccess("teller", { grants: TELLER_GRANTS }), { allowed: true });
  assert.deepEqual(evaluateChannelAccess("teller", { grants: MANAGER_GRANTS }), {
    allowed: false,
    reason: "wrong_channel",
  });
  assert.deepEqual(evaluateChannelAccess("teller", { grants: CUSTOMER_GRANTS }), {
    allowed: false,
    reason: "wrong_channel",
  });
});

test("admin portal allows managers or narrow ops client roles and blocks tellers and customers", () => {
  assert.deepEqual(evaluateChannelAccess("admin", { grants: MANAGER_GRANTS }), { allowed: true });
  assert.deepEqual(evaluateChannelAccess("admin", { grants: TELLER_GRANTS }), {
    allowed: false,
    reason: "wrong_channel",
  });
  assert.deepEqual(evaluateChannelAccess("admin", { grants: CUSTOMER_GRANTS }), {
    allowed: false,
    reason: "wrong_channel",
  });
  const opsToken = fakeJwt({
    resource_access: { "identity-provisioner-cli": { roles: ["operator"] } },
  });
  assert.deepEqual(evaluateChannelAccess("admin", { grants: [], accessToken: opsToken }), {
    allowed: true,
  });
});

test("internet banking allows customers and blocks staff-only accounts", () => {
  assert.deepEqual(evaluateChannelAccess("internet", { grants: CUSTOMER_GRANTS }), { allowed: true });
  assert.deepEqual(evaluateChannelAccess("internet", { grants: [] }), { allowed: true });
  assert.deepEqual(evaluateChannelAccess("internet", { grants: TELLER_GRANTS }), {
    allowed: false,
    reason: "wrong_channel",
  });
  assert.deepEqual(evaluateChannelAccess("internet", { grants: MANAGER_GRANTS }), {
    allowed: false,
    reason: "wrong_channel",
  });
});

test("verifyChannelAccess fails closed for staff portals on 403 and 503", async () => {
  const denied = await verifyChannelAccess({
    channel: "teller",
    identityBaseUrl: "http://localhost:8080",
    accessToken: fakeJwt({}),
    isProduction: false,
    fetchImpl: async () => new Response(null, { status: 403 }),
  });
  assert.deepEqual(denied, { allowed: false, reason: "identity_not_active" });

  const unavailable = await verifyChannelAccess({
    channel: "admin",
    identityBaseUrl: "http://localhost:8080",
    accessToken: fakeJwt({}),
    isProduction: false,
    fetchImpl: async () => {
      throw new TypeError("network down");
    },
  });
  assert.deepEqual(unavailable, { allowed: false, reason: "identity_unavailable" });

  const customerUnmapped = await verifyChannelAccess({
    channel: "internet",
    identityBaseUrl: "http://localhost:8080",
    accessToken: fakeJwt({}),
    isProduction: false,
    fetchImpl: async () => new Response(null, { status: 403 }),
  });
  assert.deepEqual(customerUnmapped, { allowed: true });
});

test("channelDeniedCopy explains each portal restriction clearly", () => {
  assert.match(channelDeniedCopy("teller", "wrong_channel").title, /Teller Portal/);
  assert.match(channelDeniedCopy("admin", "wrong_channel").title, /Admin Portal/);
  assert.match(channelDeniedCopy("internet", "wrong_channel").title, /Internet Banking/);
});
