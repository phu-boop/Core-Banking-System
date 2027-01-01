import assert from "node:assert/strict";
import test from "node:test";
import {
  auditErrorMessage,
  auditResultTone,
  buildAuditSearchQuery,
  parseAuditRecord,
  parseAuditRecordList,
  requestAuditApi,
  validateAuditSearchParams,
} from "../src/audit.mjs";

const validRecord = {
  auditRecordId: "11111111-1111-4111-8111-111111111111",
  eventId: "evt-001",
  actorId: "actor-1",
  channel: "ADMIN",
  action: "BRANCH_READ",
  resourceType: "Branch",
  resourceId: "br-1",
  organizationId: null,
  branchId: "br-1",
  result: "SUCCESS",
  correlationId: "corr-1",
  occurredAt: "2027-01-01T00:00:00Z",
  recordedAt: "2027-01-01T00:00:01Z",
};

test("validateAuditSearchParams ignores blank filters and clamps limit to 200", () => {
  const params = validateAuditSearchParams(
    new URLSearchParams("actorId=%20%20&branchId=br-1&limit=999"),
  );
  assert.deepEqual(params, { branchId: "br-1", limit: 200 });
  assert.equal(buildAuditSearchQuery(params), "branchId=br-1&limit=200");
});

test("validateAuditSearchParams rejects invalid limit or overly long filter", () => {
  assert.equal(validateAuditSearchParams(new URLSearchParams("limit=0")), null);
  assert.equal(validateAuditSearchParams(new URLSearchParams("limit=abc")), null);
  assert.equal(
    validateAuditSearchParams(new URLSearchParams(`actorId=${"a".repeat(256)}`)),
    null,
  );
});

test("parseAuditRecord and parseAuditRecordList validate required fields", () => {
  assert.deepEqual(parseAuditRecord(validRecord), validRecord);
  assert.deepEqual(parseAuditRecordList([validRecord]), [validRecord]);
  assert.equal(parseAuditRecord({ ...validRecord, auditRecordId: "not-a-uuid" }), null);
  assert.equal(parseAuditRecordList([validRecord, { broken: true }]), null);
});

test("requestAuditApi maps 403 ProblemDetails and network failures cleanly", async () => {
  const forbidden = await requestAuditApi("http://localhost:8087/v1/audit/records", "tok", {
    fetchImpl: async () =>
      new Response(JSON.stringify({ code: "AUTH.FORBIDDEN", detail: "Denied" }), {
        status: 403,
        headers: { "Content-Type": "application/problem+json" },
      }),
  });
  assert.deepEqual(forbidden, {
    ok: false,
    status: 403,
    error: "forbidden",
    problem: { code: "AUTH.FORBIDDEN", detail: "Denied" },
  });

  const down = await requestAuditApi("http://localhost:8087/v1/audit/records", "tok", {
    fetchImpl: async () => {
      throw new TypeError("fetch failed");
    },
  });
  assert.deepEqual(down, { ok: false, status: 503, error: "unavailable" });
});

test("auditResultTone and auditErrorMessage map expected states", () => {
  assert.equal(auditResultTone("SUCCESS"), "success");
  assert.equal(auditResultTone("DENIED"), "danger");
  assert.equal(auditResultTone("PENDING"), "warning");
  assert.equal(auditResultTone("OTHER"), "neutral");
  assert.match(auditErrorMessage("forbidden"), /audit:read/);
});
