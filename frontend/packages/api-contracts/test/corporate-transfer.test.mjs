import assert from "node:assert/strict";
import test from "node:test";
import {
  corporateTransferErrorMessage,
  corporateTransferStatusLabel,
  corporateTransferStatusTone,
  parseCorporateTransfer,
  requestCorporateTransferBff,
  validateCorporateTransferInput,
} from "../src/corporate-transfer.mjs";

const sampleTransfer = {
  transferId: "11111111-1111-4111-8111-111111111111",
  organizationId: "22222222-2222-4222-8222-222222222222",
  operationType: "INTERBANK",
  operationReference: "VCB-123456",
  amount: 500000,
  currency: "VND",
  approvalRequestId: "33333333-3333-4333-8333-333333333333",
  approvalPolicyVersion: 1,
  approvalStatus: "APPROVED",
  status: "UNRESOLVED_INTERBANK",
  makerSubject: "maker-1",
  correlationId: "corr-1",
  createdAt: "2027-01-01T00:00:00Z",
  updatedAt: "2027-01-01T00:00:01Z",
  paymentRequestId: "44444444-4444-4444-8444-444444444444",
  paymentStatus: "UNRESOLVED",
};

test("validateCorporateTransferInput enforces VND for INTERBANK and positive amount", () => {
  assert.deepEqual(
    validateCorporateTransferInput({
      organizationId: sampleTransfer.organizationId,
      operationType: "interbank",
      operationReference: " VCB-123 ",
      amount: "100000.50",
      currency: "vnd",
    }),
    {
      organizationId: sampleTransfer.organizationId,
      operationType: "INTERBANK",
      operationReference: "VCB-123",
      amount: "100000.50",
      currency: "VND",
    },
  );
  assert.equal(
    validateCorporateTransferInput({
      organizationId: sampleTransfer.organizationId,
      operationType: "INTERBANK",
      operationReference: "VCB-123",
      amount: "100",
      currency: "USD",
    }),
    null,
  );
  assert.equal(
    validateCorporateTransferInput({
      organizationId: sampleTransfer.organizationId,
      operationType: "INTERBANK",
      operationReference: "VCB-123",
      amount: "0",
      currency: "VND",
    }),
    null,
  );
});

test("parseCorporateTransfer supports interbank statuses and keeps warning tone for unresolved", () => {
  const parsed = parseCorporateTransfer(sampleTransfer);
  assert.equal(parsed?.status, "UNRESOLVED_INTERBANK");
  assert.equal(parsed?.amount, "500000");
  assert.equal(corporateTransferStatusTone("UNRESOLVED_INTERBANK"), "warning");
  assert.equal(corporateTransferStatusTone("INTERBANK_SETTLED"), "success");
  assert.equal(corporateTransferStatusTone("INTERBANK_FAILED"), "danger");
  assert.match(corporateTransferStatusLabel("UNRESOLVED_INTERBANK"), /đối soát/);
  assert.match(corporateTransferErrorMessage(undefined, "unavailable"), /Idempotency-Key/);
});

test("browser corporate transfer helper never forwards Authorization header", async () => {
  let captured;
  const result = await requestCorporateTransferBff("/api/transfers/corporate", {
    method: "POST",
    idempotencyKey: "idem-1",
    body: { organizationId: sampleTransfer.organizationId },
    fetchImpl: async (_url, init) => {
      captured = new Headers(init.headers);
      return new Response(JSON.stringify(sampleTransfer), { status: 200 });
    },
  });
  assert.equal(result.ok, true);
  assert.equal(captured.get("Authorization"), null);
  assert.equal(captured.get("Idempotency-Key"), "idem-1");
});
