import assert from "node:assert/strict";
import test from "node:test";
import {
  branchErrorMessage,
  buildBranchListQuery,
  parseBranch,
  parseBranchPage,
  requestBranchBff,
  validateBranchListParams,
  validateCreateBranchInput,
} from "../src/branch.mjs";

const sampleBranch = {
  branchId: "a8986a90-7d56-4e69-bf56-4819347adc49",
  code: "HCM-001",
  name: "Ho Chi Minh Main",
  status: "ACTIVE",
  createdAt: "2027-01-01T00:00:00Z",
  updatedAt: "2027-01-01T00:00:00Z",
};

test("validateCreateBranchInput normalizes code and rejects invalid inputs", () => {
  assert.deepEqual(validateCreateBranchInput({ code: " hcm-02 ", name: " HCM Branch 2 " }), {
    code: "HCM-02",
    name: "HCM Branch 2",
  });
  assert.equal(validateCreateBranchInput({ code: "bad code!", name: "Valid" }), null);
  assert.equal(validateCreateBranchInput({ code: "HCM-02", name: " " }), null);
  assert.equal(validateCreateBranchInput({ code: "HCM-02", name: "x".repeat(121) }), null);
});

test("validateBranchListParams validates status, page, and size bounds", () => {
  const params = validateBranchListParams(new URLSearchParams("status=active&page=1&size=50"));
  assert.deepEqual(params, { status: "ACTIVE", page: 1, size: 50 });
  assert.equal(buildBranchListQuery(params), "status=ACTIVE&page=1&size=50");
  assert.equal(validateBranchListParams(new URLSearchParams("status=CLOSED")), null);
  assert.equal(validateBranchListParams(new URLSearchParams("size=101")), null);
});

test("parseBranch and parseBranchPage validate response shape strictly", () => {
  assert.deepEqual(parseBranch(sampleBranch), sampleBranch);
  assert.deepEqual(
    parseBranchPage({ items: [sampleBranch], page: 0, size: 20, totalElements: 1 }),
    { items: [sampleBranch], page: 0, size: 20, totalElements: 1 },
  );
  assert.equal(parseBranch({ ...sampleBranch, status: "DELETED" }), null);
  assert.equal(parseBranchPage({ items: [], page: -1, size: 20, totalElements: 0 }), null);
});

test("browser branch BFF helper never attaches Authorization header", async () => {
  let capturedHeaders;
  const result = await requestBranchBff("/api/branches", {
    method: "POST",
    body: { code: "HN-001", name: "Hanoi" },
    fetchImpl: async (_url, init) => {
      capturedHeaders = new Headers(init.headers);
      return new Response(JSON.stringify(sampleBranch), {
        status: 201,
        headers: { "Content-Type": "application/json" },
      });
    },
  });
  assert.equal(result.ok, true);
  assert.equal(capturedHeaders.get("Authorization"), null);
  assert.match(branchErrorMessage("BRANCH.CODE_EXISTS"), /409/);
});
