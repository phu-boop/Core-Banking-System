import test from "node:test";
import assert from "node:assert/strict";
import {
  describeProvisioningError,
  isProvisioningStatus,
  isUuid,
  maskEmail,
  maskUsername,
  parseBffError,
  parseProvisioningListResponse,
  parseProvisioningResponse,
  parseRoleVersionOptions,
  provisioningRequestTypeLabel,
  provisioningStatusLabel,
  provisioningStatusTone,
  requestProvisioningApi,
  requestProvisioningBff,
  sanitizeProvisioningList,
  sanitizeProvisioningResponse,
  upstreamError,
  validateActivateInput,
  validateCreateRequestInput,
  validateDecisionInput,
  validateIdempotencyKey,
  validateListQuery,
} from "../src/user-provisioning.mjs";

const requestId = "11111111-1111-4111-8111-111111111111";
const branchId = "22222222-2222-4222-8222-222222222222";
const partyId = "33333333-3333-4333-8333-333333333333";
const keycloakUserId = "44444444-4444-4444-8444-444444444444";

const backendRequest = {
  requestId,
  requestType: "NEW_CUSTOMER",
  status: "PENDING_APPROVAL",
  branchId,
  partyId: null,
  targetUserId: "55555555-5555-4555-8555-555555555555",
  keycloakUserId: null,
  username: "customer01",
  email: "customer01@example.com",
  kycReference: "KYC-001",
  customerRequestReference: "REQ-001",
  initiator: { userId: "66666666-6666-4666-8666-666666666666", actor: "issuer\nsubject" },
  decision: null,
  appliedBy: null,
  appliedAt: null,
  activatedBy: null,
  activatedAt: null,
  createdAt: "2026-12-24T00:00:00Z",
  updatedAt: "2026-12-24T00:00:00Z",
};

function validNewCustomer() {
  return {
    requestType: "NEW_CUSTOMER",
    username: "customer01",
    email: "customer01@example.com",
    kycReference: "KYC-001",
    customerRequestReference: "REQ-001",
    note: "Mở tại quầy",
    party: {
      partyType: "INDIVIDUAL",
      displayName: "Nguyễn Văn A",
      individualProfile: {
        firstName: "A",
        lastName: "Nguyễn Văn",
        dateOfBirth: "1990-05-20",
        nationalIdHash: "a".repeat(64),
      },
    },
  };
}

test("validates create payload strictly and never accepts branchId from browser", () => {
  const valid = validateCreateRequestInput(validNewCustomer());
  assert.ok(valid);
  assert.equal(valid.firstName, "A");
  assert.equal(valid.lastName, "Nguyễn Văn");
  assert.equal(valid.party.partyType, "INDIVIDUAL");
  assert.equal(valid.branchId, undefined);

  assert.equal(validateCreateRequestInput({ ...validNewCustomer(), branchId }), null);
  assert.equal(validateCreateRequestInput({ ...validNewCustomer(), unexpected: true }), null);

  const linked = validateCreateRequestInput({
    requestType: "LINK_EXISTING_PARTY",
    partyId,
    username: "customer02",
    email: "customer02@example.com",
    kycReference: "KYC-002",
    customerRequestReference: "REQ-002",
  });
  assert.ok(linked);
  assert.equal(linked.partyId, partyId);
  assert.equal(linked.party, undefined);

  assert.equal(
    validateCreateRequestInput({
      ...validNewCustomer(),
      party: {
        ...validNewCustomer().party,
        individualProfile: { ...validNewCustomer().party.individualProfile, dateOfBirth: "2026-02-30" },
      },
    }),
    null,
  );
  assert.equal(
    validateCreateRequestInput({
      ...validNewCustomer(),
      party: {
        ...validNewCustomer().party,
        individualProfile: { ...validNewCustomer().party.individualProfile, nationalIdHash: "short" },
      },
    }),
    null,
  );
  assert.equal(
    validateCreateRequestInput({
      ...validNewCustomer(),
      party: { ...validNewCustomer().party, partyType: "ORGANIZATION" },
    }),
    null,
  );
  assert.equal(
    validateCreateRequestInput({
      requestType: "LINK_EXISTING_PARTY",
      username: "customer02",
      email: "customer02@example.com",
      kycReference: "KYC-002",
      customerRequestReference: "REQ-002",
      partyId,
      party: validNewCustomer().party,
    }),
    null,
  );
});

test("validates decisions, activation payloads, list queries and idempotency keys", () => {
  assert.deepEqual(validateDecisionInput({ decision: "APPROVE" }), { decision: "APPROVE" });
  assert.deepEqual(validateDecisionInput({ decision: "REJECT", reason: "  Thiếu KYC  " }), {
    decision: "REJECT",
    reason: "Thiếu KYC",
  });
  assert.equal(validateDecisionInput({ decision: "REJECT" }), null);
  assert.equal(validateDecisionInput({ decision: "REJECT", reason: "  " }), null);
  assert.equal(validateDecisionInput({ decision: "APPROVE", extra: true }), null);
  assert.equal(validateDecisionInput({ decision: "MAYBE" }), null);
  assert.equal(validateDecisionInput({ decision: "REJECT", reason: "x".repeat(501) }), null);

  assert.deepEqual(validateActivateInput({ activationReference: " ACT-001 " }), {
    activationReference: "ACT-001",
  });
  assert.equal(validateActivateInput({ activationReference: "" }), null);
  assert.equal(validateActivateInput({ activationReference: "ACT", extra: 1 }), null);

  assert.deepEqual(validateListQuery(undefined), { page: 0, size: 20 });
  assert.deepEqual(validateListQuery({ status: "PENDING_APPROVAL", page: "1", size: "50" }), {
    status: "PENDING_APPROVAL",
    page: 1,
    size: 50,
  });
  assert.equal(validateListQuery({ branchId }), null);
  assert.equal(validateListQuery({ page: "-1" }), null);
  assert.equal(validateListQuery({ size: "101" }), null);
  assert.equal(validateListQuery({ status: "UNKNOWN" }), null);

  assert.equal(validateIdempotencyKey(" 5f0a9c1f-1a2b-4c3d-9e8f-001122334455 "), "5f0a9c1f-1a2b-4c3d-9e8f-001122334455");
  assert.equal(validateIdempotencyKey("   "), null);
  assert.equal(validateIdempotencyKey("x".repeat(129)), null);
});

test("parses backend responses, strips actor data and masks contact fields", () => {
  assert.equal(isUuid(requestId), true);
  assert.equal(isUuid("not-a-uuid"), false);
  assert.equal(isProvisioningStatus("READY_TO_ACTIVATE"), true);
  assert.equal(isProvisioningStatus("DONE"), false);

  const parsed = parseProvisioningResponse(backendRequest);
  assert.ok(parsed);
  assert.equal(parsed.requestId, requestId);
  assert.equal(parsed.partyId, null);
  assert.equal(parsed.targetUserId, undefined);
  assert.equal(parsed.initiator, undefined);
  assert.equal(parsed.decision, null);

  const sanitized = sanitizeProvisioningResponse(parsed);
  assert.equal(sanitized.username, "cu***");
  assert.equal(sanitized.email, "c***@example.com");
  assert.equal(maskUsername("ab"), "a***");
  assert.equal(maskUsername("already***"), "already***");
  assert.equal(maskEmail("a@example.com"), "a***@example.com");

  const decided = parseProvisioningResponse({
    ...backendRequest,
    status: "APPROVED",
    keycloakUserId,
    decidedAt: "2026-12-24T01:00:00Z",
    decision: {
      decision: "APPROVE",
      decidedBy: { userId: "x", actor: "y" },
      reason: "Đủ hồ sơ",
      decidedAt: "2026-12-24T01:00:00Z",
    },
  });
  assert.ok(decided);
  assert.equal(decided.decision.decision, "APPROVE");
  assert.equal(decided.decision.reason, "Đủ hồ sơ");
  assert.equal(decided.decision.decidedBy, undefined);

  assert.equal(parseProvisioningResponse({ ...backendRequest, status: "UNKNOWN" }), null);
  assert.equal(parseProvisioningResponse({ ...backendRequest, branchId: "bad" }), null);
  assert.equal(parseProvisioningResponse({ ...backendRequest, requestId: "bad" }), null);

  const list = parseProvisioningListResponse({
    items: [backendRequest],
    page: 0,
    size: 20,
    total: 1,
  });
  assert.ok(list);
  assert.equal(list.items.length, 1);
  assert.equal(parseProvisioningListResponse({ items: [{ requestId }], page: 0, size: 20, total: 1 }), null);
  const safeList = sanitizeProvisioningList(list);
  assert.equal(safeList.items[0].email, "c***@example.com");
});

test("maps upstream and BFF errors to stable error codes", () => {
  const forbidden = upstreamError(403, { code: "GRANT_REQUIRED" });
  assert.deepEqual(forbidden, {
    ok: false,
    status: 403,
    error: "forbidden",
    code: "GRANT_REQUIRED",
  });
  assert.deepEqual(upstreamError(409, { code: "USERNAME_CONFLICT" }), {
    ok: false,
    status: 409,
    error: "conflict",
    code: "USERNAME_CONFLICT",
  });
  assert.deepEqual(upstreamError(422, { code: "INVALID_PARTY_TYPE" }), {
    ok: false,
    status: 422,
    error: "unprocessable",
    code: "INVALID_PARTY_TYPE",
  });
  assert.deepEqual(upstreamError(503, { code: "BRANCH_UNAVAILABLE" }), {
    ok: false,
    status: 503,
    error: "unavailable",
    code: "BRANCH_UNAVAILABLE",
  });
  assert.deepEqual(upstreamError(400, { code: "bad-code" }), {
    ok: false,
    status: 400,
    error: "validation_failed",
  });
  assert.deepEqual(parseBffError(409, { error: "conflict", code: "EMAIL_CONFLICT" }), {
    status: 409,
    error: "conflict",
    code: "EMAIL_CONFLICT",
  });
  assert.deepEqual(parseBffError(503, { error: "configuration_missing" }), {
    status: 503,
    error: "configuration_missing",
  });
  assert.deepEqual(parseBffError(500, null), { status: 502, error: "invalid_response" });
});

test("describes 403/409/422/503 and workflow-specific errors clearly", () => {
  assert.match(describeProvisioningError("forbidden"), /403/);
  assert.match(describeProvisioningError("conflict"), /409/);
  assert.match(describeProvisioningError("unprocessable"), /422/);
  assert.match(describeProvisioningError("unavailable"), /503/);
  assert.match(describeProvisioningError("forbidden", "SEPARATION_OF_DUTIES"), /maker-checker/);
  assert.match(describeProvisioningError("forbidden", "REQUEST_NOT_MAKER"), /người tạo/);
  assert.match(describeProvisioningError("conflict", "REQUEST_NOT_READY"), /kích hoạt/);
  assert.equal(provisioningStatusTone("COMPLETED"), "success");
  assert.equal(provisioningStatusTone("PARTIAL"), "danger");
  assert.equal(provisioningStatusLabel("READY_TO_ACTIVATE"), "Sẵn sàng kích hoạt");
  assert.equal(provisioningRequestTypeLabel("LINK_EXISTING_PARTY"), "Liên kết Party có sẵn");
});

test("server provisioning request sends bearer token, correlation id and idempotency key", async () => {
  const calls = [];
  const mockFetch = async (url, init) => {
    calls.push({ url: String(url), init });
    return new Response(JSON.stringify(backendRequest), {
      status: 201,
      headers: { "Content-Type": "application/json" },
    });
  };
  const result = await requestProvisioningApi(
    "http://identity-provisioner:8084/internal/v1/user-provisioning/requests",
    "server-token",
    { method: "POST", body: { username: "customer01" }, idempotencyKey: "key-1" },
    mockFetch,
  );
  assert.equal(result.ok, true);
  assert.equal(result.status, 201);
  assert.equal(calls.length, 1);
  assert.equal(calls[0].init.headers.Authorization, "Bearer server-token");
  assert.equal(calls[0].init.headers["Idempotency-Key"], "key-1");
  assert.match(calls[0].init.headers["X-Correlation-ID"], /^[0-9a-f-]{36}$/);
  assert.equal(calls[0].init.cache, "no-store");
  assert.equal(calls[0].init.body, JSON.stringify({ username: "customer01" }));

  const forbidden = await requestProvisioningApi(
    "http://identity-provisioner:8084/internal/v1/user-provisioning/requests",
    "token",
    { method: "POST", idempotencyKey: "key-2" },
    async () => new Response(JSON.stringify({ code: "GRANT_REQUIRED", message: "no" }), {
      status: 403,
      headers: { "Content-Type": "application/json" },
    }),
  );
  assert.deepEqual(forbidden, {
    ok: false,
    status: 403,
    error: "forbidden",
    code: "GRANT_REQUIRED",
  });

  const timeout = await requestProvisioningApi(
    "http://identity-provisioner:8084/internal/v1/user-provisioning/requests",
    "token",
    {},
    async () => {
      throw new TypeError("fetch failed");
    },
  );
  assert.deepEqual(timeout, { ok: false, status: 503, error: "unavailable" });

  const invalid = await requestProvisioningApi(
    "http://identity-provisioner:8084/internal/v1/user-provisioning/requests",
    "token",
    {},
    async () => new Response("not-json", { status: 200 }),
  );
  assert.deepEqual(invalid, { ok: false, status: 502, error: "invalid_response" });
});

test("server provisioning request reports unreadable and timed-out response bodies without hiding unexpected errors", async () => {
  const unreadable = await requestProvisioningApi(
    "http://identity-provisioner:8084/internal/v1/user-provisioning/requests",
    "token",
    {},
    async () => ({
      ok: true,
      status: 200,
      json: async () => {
        throw new TypeError("response body is unreadable");
      },
    }),
  );
  assert.deepEqual(unreadable, { ok: false, status: 502, error: "invalid_response" });

  const timedOut = await requestProvisioningApi(
    "http://identity-provisioner:8084/internal/v1/user-provisioning/requests",
    "token",
    {},
    async () => ({
      ok: true,
      status: 200,
      json: async () => {
        throw new DOMException("response body timed out", "TimeoutError");
      },
    }),
  );
  assert.deepEqual(timedOut, { ok: false, status: 503, error: "unavailable" });

  await assert.rejects(
    requestProvisioningApi(
      "http://identity-provisioner:8084/internal/v1/user-provisioning/requests",
      "token",
      {},
      async () => ({
        ok: true,
        status: 200,
        json: async () => {
          throw new Error("unexpected response failure");
        },
      }),
    ),
    /unexpected response failure/,
  );
});

test("browser BFF request never receives backend token and maps BFF errors", async () => {
  const calls = [];
  const result = await requestProvisioningBff(
    "/api/user-provisioning/requests",
    { method: "POST", body: { decision: "APPROVE" }, idempotencyKey: "key-3" },
    async (path, init) => {
      calls.push({ path, init });
      return new Response(JSON.stringify({ request: backendRequest }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    },
  );
  assert.equal(result.ok, true);
  assert.equal(calls[0].path, "/api/user-provisioning/requests");
  assert.equal(calls[0].init.headers.get("Authorization"), null);
  assert.equal(calls[0].init.headers.get("Idempotency-Key"), "key-3");
  assert.equal(calls[0].init.credentials, "same-origin");

  const conflict = await requestProvisioningBff(
    "/api/user-provisioning/requests/id/decisions",
    { method: "POST", body: { decision: "REJECT" }, idempotencyKey: "key-4" },
    async () => new Response(JSON.stringify({ error: "conflict", code: "REQUEST_NOT_PENDING" }), {
      status: 409,
      headers: { "Content-Type": "application/json" },
    }),
  );
  assert.deepEqual(conflict, {
    ok: false,
    status: 409,
    error: "conflict",
    code: "REQUEST_NOT_PENDING",
  });
});

test("browser BFF request reports unreadable and timed-out response bodies without hiding unexpected errors", async () => {
  const unreadable = await requestProvisioningBff(
    "/api/user-provisioning/requests",
    {},
    async () => ({
      ok: true,
      status: 200,
      json: async () => {
        throw new TypeError("response body is unreadable");
      },
    }),
  );
  assert.deepEqual(unreadable, { ok: false, status: 502, error: "invalid_response" });

  const timedOut = await requestProvisioningBff(
    "/api/user-provisioning/requests",
    {},
    async () => ({
      ok: true,
      status: 200,
      json: async () => {
        throw new DOMException("response body timed out", "TimeoutError");
      },
    }),
  );
  assert.deepEqual(timedOut, { ok: false, status: 503, error: "unavailable" });

  await assert.rejects(
    requestProvisioningBff(
      "/api/user-provisioning/requests",
      {},
      async () => ({
        ok: true,
        status: 200,
        json: async () => {
          throw new Error("unexpected response failure");
        },
      }),
    ),
    /unexpected response failure/,
  );
});

test("parses assignable published role version options strictly", () => {
  const valid = parseRoleVersionOptions({
    items: [
      {
        roleVersionId: requestId,
        roleCode: "RETAIL_CUSTOMER",
        displayName: "Retail Customer",
        category: "CUSTOMER",
        version: 2,
        status: "PUBLISHED",
      },
      {
        roleVersionId: branchId,
        roleCode: "BANK_TELLER",
        displayName: "Bank Teller",
        category: "EMPLOYEE",
        version: 5,
        status: "PUBLISHED",
        extraField: "ignored",
      },
    ],
  });
  assert.ok(valid);
  assert.equal(valid.items.length, 2);
  assert.equal(valid.items[0].roleCode, "RETAIL_CUSTOMER");
  assert.equal(valid.items[0].version, 2);
  assert.equal("extraField" in valid.items[1], false);

  assert.deepEqual(parseRoleVersionOptions({ items: [] }), { items: [] });
  assert.equal(parseRoleVersionOptions(null), null);
  assert.equal(parseRoleVersionOptions({ items: "bad" }), null);
  assert.equal(
    parseRoleVersionOptions({
      items: [
        {
          roleVersionId: requestId,
          roleCode: "RETAIL_CUSTOMER",
          displayName: "Retail Customer",
          category: "CUSTOMER",
          version: 1,
          status: "DRAFT",
        },
      ],
    }),
    null,
  );
  assert.equal(
    parseRoleVersionOptions({
      items: [
        {
          roleVersionId: "not-a-uuid",
          roleCode: "RETAIL_CUSTOMER",
          displayName: "Retail Customer",
          category: "CUSTOMER",
          version: 1,
          status: "PUBLISHED",
        },
      ],
    }),
    null,
  );
  assert.equal(
    parseRoleVersionOptions({
      items: [
        {
          roleVersionId: requestId,
          roleCode: "RETAIL_CUSTOMER",
          displayName: "Retail Customer",
          category: "CUSTOMER",
          version: 0,
          status: "PUBLISHED",
        },
      ],
    }),
    null,
  );
});
