import assert from "node:assert/strict";
import test from "node:test";
import {
  parseApprovalHistoryList,
  parseApprovalPolicy,
  parseApprovalRequest,
  requestCorporateBff,
  validateCorporateDecisionInput,
  validateCreatePolicyInput,
} from "../src/corporate-approval.mjs";

const UUID = "11111111-2222-4333-8444-555555555551";

test("validates multi-level policy creation and rejects invalid codes", () => {
  assert.deepEqual(
    validateCreatePolicyInput({
      operationType: "CORPORATE_TRANSFER",
      levels: [
        { roleCode: "cfo", mandateScope: "transfer_approve" },
        { roleCode: "CEO", mandateScope: "HIGH_VALUE" },
      ],
    }),
    {
      operationType: "CORPORATE_TRANSFER",
      levels: [
        { roleCode: "CFO", mandateScope: "TRANSFER_APPROVE" },
        { roleCode: "CEO", mandateScope: "HIGH_VALUE" },
      ],
    },
  );
  assert.equal(validateCreatePolicyInput({ operationType: "BAD OP", levels: [] }), null);
  assert.equal(validateCorporateDecisionInput({ decision: "REJECT", reason: "  " }), null);
});

test("parses policy, request, and append-only history responses", () => {
  const policy = parseApprovalPolicy({
    policyId: UUID,
    organizationId: UUID,
    operationType: "CORPORATE_TRANSFER",
    version: 1,
    status: "ACTIVE",
    levels: [{ stepNumber: 1, roleCode: "CFO", mandateScope: "TRANSFER_APPROVE" }],
    createdAt: "2026-12-31T06:00:00Z",
    activatedAt: "2026-12-31T06:01:00Z",
  });
  assert.equal(policy?.version, 1);

  const req = parseApprovalRequest({
    approvalId: UUID,
    organizationId: UUID,
    operationType: "CORPORATE_TRANSFER",
    operationReference: "TX-100",
    policyVersion: 1,
    status: "PENDING",
    currentStep: 1,
    submittedAt: "2026-12-31T06:02:00Z",
    completedAt: null,
  });
  assert.equal(req?.status, "PENDING");

  const history = parseApprovalHistoryList([
    {
      historyId: UUID,
      stepNumber: 1,
      actor: UUID,
      decision: "APPROVE",
      reason: "ok",
      policyVersion: 1,
      occurredAt: "2026-12-31T06:03:00Z",
      correlationId: "corr-1",
    },
  ]);
  assert.equal(history?.length, 1);
});

test("browser corporate BFF helper never sends bearer auth", async () => {
  let authHeader = null;
  const res = await requestCorporateBff(`/api/corporate/organizations/${UUID}/approvals`, {
    fetchImpl: async (_url, init) => {
      authHeader = new Headers(init.headers).get("Authorization");
      return new Response(JSON.stringify([]), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    },
  });
  assert.equal(res.ok, true);
  assert.equal(authHeader, null);
});
