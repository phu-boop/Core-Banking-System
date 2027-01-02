import assert from "node:assert/strict";
import test from "node:test";
import {
  accountOpeningErrorMessage,
  parseAccountOpeningListResponse,
  parseAccountOpeningResponse,
  requestAccountOpeningApi,
  requestAccountOpeningBff,
  validateAccountOpeningDecisionInput,
  validateAccountOpeningListQuery,
  validateCreateAccountOpeningInput,
} from "../src/account-opening.mjs";

const requestId = "11111111-1111-4111-8111-111111111111";
const partyId = "22222222-2222-4222-8222-222222222222";
const branchId = "33333333-3333-4333-8333-333333333333";
const userId = "44444444-4444-4444-8444-444444444444";

const sampleRequest = {
  requestId,
  status: "PENDING_APPROVAL",
  partyId,
  branchId,
  maskedAccountNumber: "****6789",
  accountType: "PAYMENT",
  currency: "VND",
  kycReference: "KYC-2026-0001",
  customerRequestReference: "REQ-2026-0001",
  note: "Retail payment account",
  accountId: null,
  initiator: { userId, actor: "https://issuer.test/teller" },
  decision: null,
  createdAt: "2026-12-31T00:00:00Z",
  updatedAt: "2026-12-31T00:00:00Z",
};

test("validates create input strictly and rejects browser-supplied branchId", () => {
  assert.deepEqual(
    validateCreateAccountOpeningInput({
      partyId,
      accountNumber: " 0123456789 ",
      kycReference: "KYC-1",
      customerRequestReference: "REQ-1",
      note: "note",
    }),
    {
      partyId,
      accountNumber: "0123456789",
      kycReference: "KYC-1",
      customerRequestReference: "REQ-1",
      note: "note",
    },
  );
  assert.equal(
    validateCreateAccountOpeningInput({
      partyId,
      branchId,
      accountNumber: "0123456789",
      kycReference: "KYC-1",
      customerRequestReference: "REQ-1",
    }),
    null,
  );
  assert.equal(
    validateCreateAccountOpeningInput({
      partyId,
      accountNumber: "bad!",
      kycReference: "KYC-1",
      customerRequestReference: "REQ-1",
    }),
    null,
  );
});

test("validates decisions and list queries", () => {
  assert.deepEqual(validateAccountOpeningDecisionInput({ decision: "APPROVE" }), {
    decision: "APPROVE",
  });
  assert.equal(validateAccountOpeningDecisionInput({ decision: "REJECT", reason: "  " }), null);
  assert.deepEqual(
    validateAccountOpeningDecisionInput({ decision: "REJECT", reason: "Missing KYC" }),
    { decision: "REJECT", reason: "Missing KYC" },
  );
  assert.deepEqual(
    validateAccountOpeningListQuery({ page: "0", size: "20", status: "PENDING_APPROVAL" }),
    { page: 0, size: 20, status: "PENDING_APPROVAL" },
  );
  assert.equal(validateAccountOpeningListQuery({ status: "BOGUS" }), null);
});

test("parses masked responses and rejects unmasked numbers", () => {
  assert.deepEqual(parseAccountOpeningResponse(sampleRequest), sampleRequest);
  assert.equal(
    parseAccountOpeningResponse({ ...sampleRequest, maskedAccountNumber: "0123456789" }),
    null,
  );
  assert.deepEqual(
    parseAccountOpeningListResponse({
      items: [
        {
          requestId,
          status: "PENDING_APPROVAL",
          partyId,
          branchId,
          maskedAccountNumber: "****6789",
          accountType: "PAYMENT",
          currency: "VND",
          kycReference: "KYC-2026-0001",
          customerRequestReference: "REQ-2026-0001",
          accountId: null,
          createdAt: "2026-12-31T00:00:00Z",
          updatedAt: "2026-12-31T00:00:00Z",
        },
      ],
      page: 0,
      size: 20,
      total: 1,
    })?.total,
    1,
  );
});

test("preserves RFC 9457 problem details and never forwards token from browser helper", async () => {
  let receivedHeaders;
  const apiRes = await requestAccountOpeningApi(
    "http://account-service:8085/v1/account-opening-requests/1/decisions",
    "secret-tok",
    { method: "POST", body: { decision: "APPROVE" }, idempotencyKey: "k1", correlationId: "c1" },
    async (_url, opts) => {
      receivedHeaders = opts.headers;
      return new Response(
        JSON.stringify({
          code: "ACCOUNT_OPENING.MAKER_CHECKER_VIOLATION",
          detail: "Approver must be different from initiator",
          correlationId: "c1",
        }),
        { status: 403, headers: { "Content-Type": "application/problem+json" } },
      );
    },
  );
  assert.equal(receivedHeaders.Authorization, "Bearer secret-tok");
  assert.equal(receivedHeaders["Idempotency-Key"], "k1");
  assert.equal(apiRes.ok, false);
  assert.equal(apiRes.problem?.code, "ACCOUNT_OPENING.MAKER_CHECKER_VIOLATION");
  assert.match(accountOpeningErrorMessage(apiRes.problem?.code, apiRes.error), /tự phê duyệt/);

  let bffHeaders;
  const bffRes = await requestAccountOpeningBff(
    "/api/account-opening/requests",
    { method: "GET" },
    async (_url, opts) => {
      bffHeaders = opts.headers;
      return new Response(JSON.stringify({ error: "forbidden", problem: apiRes.problem }), {
        status: 403,
      });
    },
  );
  assert.equal("Authorization" in bffHeaders, false);
  assert.equal(bffRes.ok, false);
  assert.equal(bffRes.problem?.code, "ACCOUNT_OPENING.MAKER_CHECKER_VIOLATION");
});

test("account opening cancellation returns a maker-only error message", () => {
  assert.match(
    accountOpeningErrorMessage("ACCOUNT_OPENING.REQUEST_NOT_MAKER", "forbidden"),
    /người tạo/,
  );
  assert.match(
    accountOpeningErrorMessage("ACCOUNT_OPENING.INVALID_STATE", "conflict"),
    /không còn.*chờ phê duyệt/,
  );
});
