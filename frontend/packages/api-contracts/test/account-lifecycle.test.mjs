import assert from "node:assert/strict";
import test from "node:test";
import {
  parseLifecycleResponse,
  requestLifecycleBff,
  validateCreateLifecycleInput,
  validateLifecycleDecisionInput,
} from "../src/account-lifecycle.mjs";

const UUID = "11111111-2222-4333-8444-555555555551";

test("validates lifecycle create input and rejects browser-supplied branchId", () => {
  assert.deepEqual(
    validateCreateLifecycleInput({ accountId: UUID, action: "BLOCK", reason: "  Fraud alert  " }),
    { accountId: UUID, action: "BLOCK", reason: "Fraud alert" },
  );
  assert.equal(
    validateCreateLifecycleInput({ accountId: UUID, branchId: UUID, action: "BLOCK", reason: "ok" }),
    null,
  );
  assert.equal(validateCreateLifecycleInput({ accountId: UUID, action: "DELETE", reason: "ok" }), null);
  assert.equal(validateCreateLifecycleInput({ accountId: UUID, action: "BLOCK", reason: "  " }), null);
});

test("validates decisions and masked lifecycle responses", () => {
  assert.equal(validateLifecycleDecisionInput({ decision: "REJECT", reason: " " }), null);
  assert.deepEqual(validateLifecycleDecisionInput({ decision: "APPROVE" }), { decision: "APPROVE" });

  const sample = {
    requestId: UUID,
    accountId: UUID,
    maskedAccountNumber: "****6789",
    partyId: UUID,
    branchId: UUID,
    action: "BLOCK",
    fromStatus: "ACTIVE",
    targetStatus: "BLOCKED",
    status: "PENDING_APPROVAL",
    reason: "Fraud alert",
    initiator: { userId: UUID },
    decision: null,
    correlationId: "corr-1",
    createdAt: "2026-12-31T06:00:00Z",
    updatedAt: "2026-12-31T06:00:00Z",
  };
  assert.equal(parseLifecycleResponse(sample)?.maskedAccountNumber, "****6789");
  assert.equal(parseLifecycleResponse({ ...sample, maskedAccountNumber: "0123456789" }), null);
});

test("browser lifecycle BFF helper never sends bearer token", async () => {
  let authHeader = null;
  const res = await requestLifecycleBff("/api/account-lifecycle/requests", {
    fetchImpl: async (_url, init) => {
      authHeader = new Headers(init.headers).get("Authorization");
      return new Response(JSON.stringify({ items: [], page: 0, size: 20, total: 0 }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    },
  });
  assert.equal(res.ok, true);
  assert.equal(authHeader, null);
});
