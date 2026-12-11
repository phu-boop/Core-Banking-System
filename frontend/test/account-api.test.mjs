import assert from "node:assert/strict";
import test from "node:test";
import {
  parseAccountList,
  requestAccountList,
  requestAccountProxy,
} from "../src/lib/account-api-core.mjs";

const accountId = "1c29a3c8-5d8d-494d-aee2-7e365b713789";

function accountListResponse(accounts = []) {
  return { accounts };
}

function accountSummary(overrides = {}) {
  return {
    accountId,
    maskedAccountNumber: "****1234",
    accountType: "PAYMENT",
    currency: "VND",
    status: "ACTIVE",
    ...overrides,
  };
}

function response(status, payload) {
  return {
    status,
    ok: status >= 200 && status < 300,
    json: async () => payload,
  };
}

test("parses an empty successful list and only exposes the account summary fields", () => {
  assert.deepEqual(parseAccountList(accountListResponse()), []);
  assert.deepEqual(parseAccountList(accountListResponse([{
    ...accountSummary(),
    accountNumber: "DEMO-ACC-OWNER-1234",
    partyId: accountId,
    balance: 100,
  }])), [{
    accountId,
    maskedAccountNumber: "****1234",
    accountType: "PAYMENT",
    currency: "VND",
    status: "ACTIVE",
  }]);
});

test("rejects malformed or unmasked account summaries", () => {
  assert.equal(parseAccountList({ accounts: "not-an-array" }), null);
  assert.equal(parseAccountList(accountListResponse([
    accountSummary({ maskedAccountNumber: "DEMO-ACC-1234" }),
  ])), null);
  assert.equal(parseAccountList(accountListResponse([
    accountSummary({ status: "UNKNOWN" }),
  ])), null);
});

test("forwards the token without caching and returns a validated account list", async () => {
  let receivedOptions;
  const result = await requestAccountList("http://localhost:8083/v1/accounts", "secret-token", async (_url, options) => {
    receivedOptions = options;
    return response(200, accountListResponse([accountSummary()]));
  });

  assert.deepEqual(result, { status: "authenticated", accounts: [accountSummary()] });
  assert.equal(receivedOptions.method, "GET");
  assert.equal(receivedOptions.headers.Authorization, "Bearer secret-token");
  assert.equal(receivedOptions.cache, "no-store");
  assert.equal(receivedOptions.redirect, "error");
});

test("keeps authorization, invalid response, and service failure distinct from an empty list", async () => {
  assert.deepEqual(
    await requestAccountList("/accounts", "token", async () => response(401)),
    { status: "unauthorized" },
  );
  assert.deepEqual(
    await requestAccountList("/accounts", "token", async () => response(403)),
    { status: "forbidden" },
  );
  assert.deepEqual(
    await requestAccountList("/accounts", "token", async () => response(503)),
    { status: "unavailable" },
  );
  assert.deepEqual(
    await requestAccountList("/accounts", "token", async () => response(200, { accounts: "bad" })),
    { status: "invalid-response" },
  );
});

test("browser account request uses the same-origin proxy and never sends the access token", async () => {
  let receivedUrl;
  let receivedOptions;
  const result = await requestAccountProxy(async (url, options) => {
    receivedUrl = url;
    receivedOptions = options;
    return response(200, accountListResponse([accountSummary()]));
  });

  assert.equal(receivedUrl, "/api/accounts");
  assert.equal(receivedOptions.credentials, "same-origin");
  assert.equal(receivedOptions.cache, "no-store");
  assert.equal("Authorization" in receivedOptions.headers, false);
  assert.deepEqual(result, { status: "authenticated", accounts: [accountSummary()] });
});

test("maps proxy authorization and service failures to distinct UI outcomes", async () => {
  assert.deepEqual(
    await requestAccountProxy(async () => response(401)),
    { status: "unauthorized" },
  );
  assert.deepEqual(
    await requestAccountProxy(async () => response(403)),
    { status: "forbidden" },
  );
  assert.deepEqual(
    await requestAccountProxy(async () => response(502)),
    { status: "invalid-response" },
  );
  assert.deepEqual(
    await requestAccountProxy(async () => response(503, { error: "configuration_missing" })),
    { status: "configuration-missing" },
  );
  assert.deepEqual(
    await requestAccountProxy(async () => response(503, { error: "unavailable" })),
    { status: "unavailable" },
  );
});
