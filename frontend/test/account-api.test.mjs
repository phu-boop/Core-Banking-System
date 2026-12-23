import assert from "node:assert/strict";
import test from "node:test";
import {
  formatPostedBalance,
  parseAccountBalance,
  parseAccountList,
  requestAccountBalance,
  requestAccountBalanceProxy,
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

test("validates exact posted balances and preserves zero and decimal precision", () => {
  const asOf = "2026-12-21T12:00:00Z";
  assert.deepEqual(parseAccountBalance({
    accountId,
    currency: "VND",
    postedBalance: "9007199254740993.25",
    asOf,
  }, accountId, "VND"), {
    accountId,
    currency: "VND",
    postedBalance: "9007199254740993.25",
    asOf,
  });
  assert.equal(formatPostedBalance("9007199254740993.25", "VND"), "9.007.199.254.740.993,25 VND");
  assert.equal(formatPostedBalance("0", "VND"), "0,00 VND");
});

test("rejects a balance for the wrong account, currency, amount, or timestamp", () => {
  const valid = {
    accountId,
    currency: "VND",
    postedBalance: "12.50",
    asOf: "2026-12-21T12:00:00Z",
  };
  assert.equal(parseAccountBalance({ ...valid, accountId: "e3da5acc-3f9f-45bf-bc34-5e79fc582ddf" }, accountId, "VND"), null);
  assert.equal(parseAccountBalance({ ...valid, currency: "USD" }, accountId, "VND"), null);
  assert.equal(parseAccountBalance({ ...valid, postedBalance: "1e9" }, accountId, "VND"), null);
  assert.equal(parseAccountBalance({ ...valid, postedBalance: "NaN" }, accountId, "VND"), null);
  assert.equal(parseAccountBalance({ ...valid, asOf: "not-a-time" }, accountId, "VND"), null);
});

test("balance requests use server bearer auth and distinguish failures from zero", async () => {
  let receivedOptions;
  assert.deepEqual(
    await requestAccountBalance(
      "/v1/accounts/balance",
      "server-token",
      accountId,
      "VND",
      async (_url, options) => {
        receivedOptions = options;
        return response(200, {
          accountId,
          currency: "VND",
          postedBalance: "0.00",
          asOf: "2026-12-21T12:00:00Z",
        });
      },
    ),
    {
      status: "loaded",
      balance: {
        accountId,
        currency: "VND",
        postedBalance: "0.00",
        asOf: "2026-12-21T12:00:00Z",
      },
    },
  );
  assert.equal(receivedOptions.headers.Authorization, "Bearer server-token");
  assert.equal(receivedOptions.cache, "no-store");

  assert.deepEqual(
    await requestAccountBalance("/balance", "token", accountId, "VND", async () => response(503)),
    { status: "unavailable" },
  );
  assert.deepEqual(
    await requestAccountBalance("/balance", "token", accountId, "VND", async () => response(200, {
      accountId,
      currency: "VND",
      postedBalance: "bad",
      asOf: "2026-12-21T12:00:00Z",
    })),
    { status: "invalid-response" },
  );
});

test("browser balance requests use same-origin proxy and never send bearer tokens", async () => {
  let receivedUrl;
  let receivedOptions;
  const result = await requestAccountBalanceProxy(accountId, "VND", async (url, options) => {
    receivedUrl = url;
    receivedOptions = options;
    return response(200, {
      accountId,
      currency: "VND",
      postedBalance: "35.10",
      asOf: "2026-12-21T12:00:00Z",
    });
  });

  assert.equal(receivedUrl, `/api/accounts/${accountId}/balance`);
  assert.equal(receivedOptions.credentials, "same-origin");
  assert.equal("Authorization" in receivedOptions.headers, false);
  assert.deepEqual(result, {
    status: "loaded",
    balance: {
      accountId,
      currency: "VND",
      postedBalance: "35.10",
      asOf: "2026-12-21T12:00:00Z",
    },
  });
});
