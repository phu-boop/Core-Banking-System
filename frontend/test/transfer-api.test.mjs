import assert from "node:assert/strict";
import test from "node:test";
import {
  parseRetailTransferCommand,
  parseTransferRecord,
  requestTransferApi,
  requestTransferProxy,
} from "../src/lib/transfer-api-core.mjs";

const sourceAccountId = "1c29a3c8-5d8d-494d-aee2-7e365b713789";
const destinationAccountId = "30a2be95-7c33-4a06-9075-ea10954f332c";
const processingBranchId = "ec15165c-841e-4e31-bd37-e9c4dd9d7af1";
const transferId = "82936e5c-bf63-4df3-943a-10177e4b0621";
const transactionId = "6e514ebf-4f82-4923-b2a7-c4781bb03f5c";
const journalId = "5c977b03-6889-49b2-ad50-3655dc9af93c";

function retailTransfer(overrides = {}) {
  return {
    transferId,
    transactionId,
    operationType: "INTERNAL",
    sourceAccountId,
    destinationAccountId,
    processingBranchId,
    amount: 1250.5,
    currency: "VND",
    status: "PROCESSING",
    ledgerJournalId: null,
    correlationId: "corr-1",
    createdAt: "2026-12-15T00:00:00Z",
    updatedAt: "2026-12-15T00:00:01Z",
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

test("server builds an internal transfer command with its configured branch", () => {
  assert.deepEqual(
    parseRetailTransferCommand(
      { sourceAccountId, destinationAccountId, amount: "1250.50" },
      processingBranchId,
    ),
    {
      operationType: "INTERNAL",
      sourceAccountId,
      destinationAccountId,
      processingBranchId,
      amount: "1250.50",
      currency: "VND",
    },
  );
});

test("rejects malformed, zero, over-scale, same-account and browser-supplied scope", () => {
  for (const command of [
    { sourceAccountId, destinationAccountId, amount: "0" },
    { sourceAccountId, destinationAccountId, amount: "1.001" },
    { sourceAccountId, destinationAccountId, amount: "1e3" },
    { sourceAccountId, destinationAccountId: sourceAccountId, amount: "1" },
    { sourceAccountId, destinationAccountId, amount: "1", processingBranchId },
    { sourceAccountId: "bad-id", destinationAccountId, amount: "1" },
  ]) {
    assert.equal(parseRetailTransferCommand(command, processingBranchId), null);
  }
  assert.equal(
    parseRetailTransferCommand({ sourceAccountId, destinationAccountId, amount: "1" }, "bad-branch"),
    null,
  );
});

test("parses only supported retail transfer records and preserves backend status", () => {
  assert.deepEqual(parseTransferRecord(retailTransfer({ status: "SETTLED", ledgerJournalId: journalId })), {
    transferId,
    transactionId,
    operationType: "INTERNAL",
    sourceAccountId,
    destinationAccountId,
    processingBranchId,
    amount: "1250.5",
    currency: "VND",
    status: "SETTLED",
    ledgerJournalId: journalId,
    correlationId: "corr-1",
  });
  assert.equal(parseTransferRecord(retailTransfer({ status: "INTERBANK_SETTLED" })), null);
  assert.equal(parseTransferRecord(retailTransfer({ operationType: "WITHDRAWAL" })), null);
});

test("posts decimal-string amount and the same idempotency key without caching", async () => {
  let receivedUrl;
  let receivedOptions;
  const command = parseRetailTransferCommand(
    { sourceAccountId, destinationAccountId, amount: "900719925474099.99" },
    processingBranchId,
  );
  const result = await requestTransferApi(
    "http://localhost:8087/v1/transfers/internal",
    "server-token",
    { method: "POST", body: command, idempotencyKey: "idem-1" },
    async (url, options) => {
      receivedUrl = url;
      receivedOptions = options;
      return response(200, retailTransfer());
    },
  );

  assert.equal(result.status, "ok");
  assert.equal(receivedUrl, "http://localhost:8087/v1/transfers/internal");
  assert.equal(receivedOptions.headers.Authorization, "Bearer server-token");
  assert.equal(receivedOptions.headers["Idempotency-Key"], "idem-1");
  assert.equal(receivedOptions.cache, "no-store");
  assert.equal(JSON.parse(receivedOptions.body).amount, "900719925474099.99");
});

test("maps transfer API business and authorization failures explicitly", async () => {
  assert.deepEqual(
    await requestTransferApi("/transfer", "token", { method: "GET" }, async () => response(401)),
    { status: "unauthorized" },
  );
  assert.deepEqual(
    await requestTransferApi("/transfer", "token", { method: "GET" }, async () => response(403)),
    { status: "forbidden" },
  );
  assert.deepEqual(
    await requestTransferApi("/transfer", "token", { method: "POST" }, async () => response(404)),
    { status: "not-found" },
  );
  assert.deepEqual(
    await requestTransferApi("/transfer", "token", { method: "POST" }, async () => response(409)),
    { status: "conflict" },
  );
  assert.deepEqual(
    await requestTransferApi("/transfer", "token", { method: "POST" }, async () => response(422)),
    { status: "insufficient-funds" },
  );
  assert.deepEqual(
    await requestTransferApi("/transfer", "token", { method: "POST" }, async () => response(503)),
    { status: "unavailable" },
  );
});

test("browser transfer requests use same-origin proxy and never forward a bearer token", async () => {
  let receivedUrl;
  let receivedOptions;
  const result = await requestTransferProxy(
    async (url, options) => {
      receivedUrl = url;
      receivedOptions = options;
      return response(200, { transfer: retailTransfer() });
    },
    {
      method: "POST",
      body: { sourceAccountId, destinationAccountId, amount: "12.00" },
      idempotencyKey: "idem-browser",
    },
  );

  assert.equal(receivedUrl, "/api/transfers/internal");
  assert.equal(receivedOptions.credentials, "same-origin");
  assert.equal(receivedOptions.headers["Idempotency-Key"], "idem-browser");
  assert.equal("Authorization" in receivedOptions.headers, false);
  assert.deepEqual(result, { status: "ok", transfer: parseTransferRecord(retailTransfer()) });
});

test("proxy keeps processing distinct from unavailable and settled", async () => {
  assert.deepEqual(
    await requestTransferProxy(async () => response(200, { transfer: retailTransfer() })),
    { status: "ok", transfer: parseTransferRecord(retailTransfer()) },
  );
  assert.deepEqual(
    await requestTransferProxy(async () => response(503, { error: "unavailable" })),
    { status: "unavailable" },
  );
  assert.deepEqual(
    await requestTransferProxy(async () => response(503, { error: "configuration_missing" })),
    { status: "configuration-missing" },
  );
  assert.deepEqual(
    await requestTransferProxy(async () => response(422, { error: "insufficient_funds" })),
    { status: "insufficient-funds" },
  );
});

test("unparseable success payloads and timeouts never become successful transfer results", async () => {
  assert.deepEqual(
    await requestTransferApi("/transfer", "token", { method: "POST" }, async () => response(200, {})),
    { status: "invalid-response" },
  );
  assert.deepEqual(
    await requestTransferApi("/transfer", "token", { method: "POST" }, async () => {
      throw new DOMException("timed out", "TimeoutError");
    }),
    { status: "unavailable" },
  );
});
