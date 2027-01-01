import assert from "node:assert/strict";
import test from "node:test";
import {
  cashErrorMessage,
  cashStatusTone,
  parseCashReceipt,
  parseCashTransaction,
  requestCashBff,
  validateCashDecisionInput,
  validateCreateCashInput,
} from "../src/teller-cash.mjs";

const sampleTx = {
  transactionId: "11111111-1111-4111-8111-111111111111",
  operationKey: "cash:11111111-1111-4111-8111-111111111111",
  branchId: "22222222-2222-4222-8222-222222222222",
  drawerId: "33333333-3333-4333-8333-333333333333",
  accountId: "44444444-4444-4444-8444-444444444444",
  maskedAccountNumber: "****1234",
  type: "WITHDRAWAL",
  amount: 60000000,
  currency: "VND",
  status: "UNKNOWN",
  makerUserId: "55555555-5555-4555-8555-555555555555",
  checkerUserId: null,
  ledgerJournalId: null,
  referenceNote: "Counter withdrawal",
  rejectionReason: null,
  correlationId: "corr-1",
  createdAt: "2027-01-01T00:00:00Z",
  updatedAt: "2027-01-01T00:00:01Z",
  postedAt: null,
  receiptId: null,
};

test("validateCreateCashInput rejects browser-supplied branchId and non-VND currency", () => {
  assert.equal(
    validateCreateCashInput({ branchId: sampleTx.branchId, accountId: sampleTx.accountId, amount: "1000", currency: "VND" }),
    null,
  );
  assert.equal(
    validateCreateCashInput({ accountId: sampleTx.accountId, amount: "1000", currency: "USD" }),
    null,
  );
  assert.deepEqual(
    validateCreateCashInput({ accountId: sampleTx.accountId, amount: "500000", currency: "vnd", referenceNote: " Note " }),
    { accountId: sampleTx.accountId, amount: "500000", currency: "VND", referenceNote: "Note" },
  );
});

test("parseCashTransaction requires masked account and handles UNKNOWN warning state", () => {
  assert.equal(parseCashTransaction({ ...sampleTx, maskedAccountNumber: "1234567890" }), null);
  assert.equal(parseCashTransaction(sampleTx)?.status, "UNKNOWN");
  assert.equal(cashStatusTone("UNKNOWN"), "warning");
  assert.equal(validateCashDecisionInput({ decision: "REJECT" }), null);
  assert.match(cashErrorMessage("CASH.MAKER_CHECKER_VIOLATION"), /409/);
});

test("parseCashReceipt and browser BFF helper keep tokens off the browser", async () => {
  const receipt = parseCashReceipt({
    receiptId: "66666666-6666-4666-8666-666666666666",
    receiptNumber: "RCP-1",
    transactionId: sampleTx.transactionId,
    branchId: sampleTx.branchId,
    reprintCount: 1,
    snapshotJson: "{}",
    issuedAt: "2027-01-01T00:00:00Z",
    copy: true,
  });
  assert.equal(receipt?.copy, true);
  let headers;
  const res = await requestCashBff("/api/cash/deposits", {
    method: "POST",
    idempotencyKey: "idem-1",
    body: { accountId: sampleTx.accountId, amount: "1000", currency: "VND" },
    fetchImpl: async (_url, init) => {
      headers = new Headers(init.headers);
      return new Response(JSON.stringify(sampleTx), { status: 200 });
    },
  });
  assert.equal(res.ok, true);
  assert.equal(headers.get("Authorization"), null);
  assert.equal(headers.get("Idempotency-Key"), "idem-1");
});
