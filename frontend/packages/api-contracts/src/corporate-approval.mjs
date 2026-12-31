const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const codePattern = /^[A-Z][A-Z0-9_]{0,63}$/;
const opTypePattern = /^\S{1,64}$/;
const policyStatuses = new Set(["DRAFT", "ACTIVE", "RETIRED", "SUPERSEDED"]);
const approvalStatuses = new Set(["PENDING", "APPROVED", "REJECTED"]);
const decisions = new Set(["APPROVE", "REJECT"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

export function validateIdempotencyKey(value) {
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  return trimmed.length >= 1 && trimmed.length <= 128 ? trimmed : null;
}

export function validateCreatePolicyInput(value) {
  if (!isRecord(value)) return null;
  if (typeof value.operationType !== "string" || !opTypePattern.test(value.operationType.trim())) {
    return null;
  }
  if (!Array.isArray(value.levels) || value.levels.length < 1 || value.levels.length > 10) {
    return null;
  }
  const levels = [];
  for (const level of value.levels) {
    if (!isRecord(level)) return null;
    if (typeof level.roleCode !== "string" || typeof level.mandateScope !== "string") return null;
    const roleCode = level.roleCode.trim().toUpperCase();
    const mandateScope = level.mandateScope.trim().toUpperCase();
    if (!codePattern.test(roleCode) || !codePattern.test(mandateScope)) return null;
    levels.push({ roleCode, mandateScope });
  }
  return { operationType: value.operationType.trim(), levels };
}

export function validateCorporateDecisionInput(value) {
  if (!isRecord(value)) return null;
  if (typeof value.decision !== "string" || !decisions.has(value.decision)) return null;
  let reason;
  if (value.reason !== undefined && value.reason !== null) {
    if (typeof value.reason !== "string") return null;
    const trimmed = value.reason.trim();
    if (trimmed.length > 1024) return null;
    if (trimmed.length > 0) reason = trimmed;
  }
  if (value.decision === "REJECT" && !reason) return null;
  return { decision: value.decision, ...(reason ? { reason } : {}) };
}

export function parseApprovalPolicy(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.policyId) || !isUuid(value.organizationId)) return null;
  if (typeof value.operationType !== "string" || !value.operationType) return null;
  if (!Number.isSafeInteger(value.version) || value.version < 1) return null;
  if (typeof value.status !== "string" || !policyStatuses.has(value.status)) return null;
  if (!Array.isArray(value.levels)) return null;
  if (!isValidTimestamp(value.createdAt)) return null;
  if (value.activatedAt !== null && value.activatedAt !== undefined && !isValidTimestamp(value.activatedAt)) {
    return null;
  }
  const levels = [];
  for (const level of value.levels) {
    if (!isRecord(level)) return null;
    if (!Number.isSafeInteger(level.stepNumber) || level.stepNumber < 1) return null;
    if (typeof level.roleCode !== "string" || typeof level.mandateScope !== "string") return null;
    levels.push({
      stepNumber: level.stepNumber,
      roleCode: level.roleCode,
      mandateScope: level.mandateScope,
    });
  }
  return {
    policyId: value.policyId,
    organizationId: value.organizationId,
    operationType: value.operationType,
    version: value.version,
    status: value.status,
    levels,
    createdAt: value.createdAt,
    activatedAt: value.activatedAt ?? null,
  };
}

export function parseApprovalPolicyList(value) {
  if (!Array.isArray(value)) return null;
  const items = value.map(parseApprovalPolicy);
  return items.some((item) => item === null) ? null : items;
}

export function parseApprovalRequest(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.approvalId) || !isUuid(value.organizationId)) return null;
  if (typeof value.operationType !== "string" || typeof value.operationReference !== "string") return null;
  if (!Number.isSafeInteger(value.policyVersion) || value.policyVersion < 1) return null;
  if (typeof value.status !== "string" || !approvalStatuses.has(value.status)) return null;
  if (value.currentStep !== null && value.currentStep !== undefined && !Number.isSafeInteger(value.currentStep)) {
    return null;
  }
  if (!isValidTimestamp(value.submittedAt)) return null;
  if (value.completedAt !== null && value.completedAt !== undefined && !isValidTimestamp(value.completedAt)) {
    return null;
  }
  return {
    approvalId: value.approvalId,
    organizationId: value.organizationId,
    operationType: value.operationType,
    operationReference: value.operationReference,
    policyVersion: value.policyVersion,
    status: value.status,
    currentStep: value.currentStep ?? null,
    submittedAt: value.submittedAt,
    completedAt: value.completedAt ?? null,
  };
}

export function parseApprovalRequestList(value) {
  if (!Array.isArray(value)) return null;
  const items = value.map(parseApprovalRequest);
  return items.some((item) => item === null) ? null : items;
}

export function parseApprovalDecision(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.approvalId) || !isUuid(value.historyId)) return null;
  if (typeof value.status !== "string" || !approvalStatuses.has(value.status)) return null;
  if (value.currentStep !== null && value.currentStep !== undefined && !Number.isSafeInteger(value.currentStep)) {
    return null;
  }
  return {
    approvalId: value.approvalId,
    status: value.status,
    currentStep: value.currentStep ?? null,
    historyId: value.historyId,
  };
}

export function parseApprovalHistoryItem(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.historyId)) return null;
  if (!Number.isSafeInteger(value.stepNumber) || value.stepNumber < 1) return null;
  if (typeof value.actor !== "string") return null;
  if (typeof value.decision !== "string" || !decisions.has(value.decision)) return null;
  if (!Number.isSafeInteger(value.policyVersion) || value.policyVersion < 1) return null;
  if (!isValidTimestamp(value.occurredAt)) return null;
  return {
    historyId: value.historyId,
    stepNumber: value.stepNumber,
    actor: value.actor,
    decision: value.decision,
    reason: typeof value.reason === "string" ? value.reason : null,
    policyVersion: value.policyVersion,
    occurredAt: value.occurredAt,
    correlationId: typeof value.correlationId === "string" ? value.correlationId : "",
  };
}

export function parseApprovalHistoryList(value) {
  if (!Array.isArray(value)) return null;
  const items = value.map(parseApprovalHistoryItem);
  return items.some((item) => item === null) ? null : items;
}

function parseProblem(payload) {
  if (!isRecord(payload)) return undefined;
  const code = typeof payload.code === "string" ? payload.code : undefined;
  const detail = typeof payload.detail === "string" ? payload.detail : undefined;
  const correlationId = typeof payload.correlationId === "string" ? payload.correlationId : undefined;
  if (!code && !detail && !correlationId) return undefined;
  return {
    ...(code ? { code } : {}),
    ...(detail ? { detail } : {}),
    ...(correlationId ? { correlationId } : {}),
  };
}

function errorKeyFromStatus(status) {
  if (status === 400) return "validation_failed";
  if (status === 401) return "unauthorized";
  if (status === 403) return "forbidden";
  if (status === 404) return "not_found";
  if (status === 409) return "conflict";
  if (status === 422) return "unprocessable";
  if (status === 502) return "invalid_response";
  return "unavailable";
}

function isTimeoutError(error) {
  return error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError");
}

export async function requestCorporateApi(
  url,
  accessToken,
  { method = "GET", body, idempotencyKey, correlationId, fetchImpl = fetch } = {},
) {
  const headers = new Headers({
    Accept: "application/json",
    Authorization: `Bearer ${accessToken}`,
  });
  if (body !== undefined) headers.set("Content-Type", "application/json");
  if (idempotencyKey) headers.set("Idempotency-Key", idempotencyKey);
  if (correlationId) headers.set("X-Correlation-ID", correlationId);

  let response;
  try {
    response = await fetchImpl(url, {
      method,
      headers,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(10_000),
    });
  } catch (error) {
    if (isTimeoutError(error) || error instanceof TypeError) {
      return { ok: false, status: 503, error: "unavailable" };
    }
    throw error;
  }

  let payload = null;
  let isJson = true;
  try {
    payload = await response.json();
  } catch (error) {
    if (!(error instanceof SyntaxError)) throw error;
    isJson = false;
  }

  if (!response.ok) {
    const problem = isJson ? parseProblem(payload) : undefined;
    return {
      ok: false,
      status: response.status,
      error: errorKeyFromStatus(response.status),
      ...(problem ? { problem } : {}),
    };
  }
  if (!isJson) {
    return { ok: false, status: 502, error: "invalid_response" };
  }
  return { ok: true, status: response.status, payload };
}

export async function requestCorporateBff(
  path,
  { method = "GET", body, idempotencyKey, fetchImpl = fetch } = {},
) {
  const headers = new Headers({ Accept: "application/json" });
  if (body !== undefined) headers.set("Content-Type", "application/json");
  if (idempotencyKey) headers.set("Idempotency-Key", idempotencyKey);

  let response;
  try {
    response = await fetchImpl(path, {
      method,
      headers,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      credentials: "same-origin",
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(10_000),
    });
  } catch (error) {
    if (isTimeoutError(error)) {
      return { ok: false, status: 503, error: "unavailable" };
    }
    throw error;
  }

  let payload = null;
  let isJson = true;
  try {
    payload = await response.json();
  } catch (error) {
    if (!(error instanceof SyntaxError)) throw error;
    isJson = false;
  }

  if (!response.ok) {
    const error =
      isJson && isRecord(payload) && typeof payload.error === "string"
        ? payload.error
        : errorKeyFromStatus(response.status);
    const problem = isJson && isRecord(payload) ? parseProblem(payload.problem) : undefined;
    return { ok: false, status: response.status, error, ...(problem ? { problem } : {}) };
  }
  if (!isJson) {
    return { ok: false, status: 502, error: "invalid_response" };
  }
  return { ok: true, status: response.status, payload };
}

export function corporateStatusLabel(status) {
  switch (status) {
    case "PENDING":
      return "Chờ duyệt";
    case "APPROVED":
      return "Đã duyệt";
    case "REJECTED":
      return "Đã từ chối";
    case "DRAFT":
      return "Nháp";
    case "ACTIVE":
      return "Đang áp dụng";
    case "SUPERSEDED":
      return "Đã thay thế";
    case "RETIRED":
      return "Ngưng dùng";
    default:
      return status;
  }
}

export function corporateStatusTone(status) {
  switch (status) {
    case "APPROVED":
    case "ACTIVE":
      return "success";
    case "PENDING":
    case "DRAFT":
      return "warning";
    case "REJECTED":
      return "danger";
    default:
      return "neutral";
  }
}

export function corporateErrorMessage(code, fallback) {
  switch (code) {
    case "CORPORATE.MAKER_CHECKER_VIOLATION":
      return "Người duyệt không được trùng với người tạo yêu cầu (maker-checker).";
    case "CORPORATE.APPROVER_NOT_ELIGIBLE":
      return "Bạn chưa có Membership/Mandate ACTIVE phù hợp với cấp duyệt hiện tại (403).";
    case "CORPORATE.APPROVAL_POLICY_CONFLICT":
    case "CORPORATE.APPROVAL_REQUEST_CONFLICT":
      return "Xung đột trạng thái policy hoặc yêu cầu phê duyệt (409).";
    case "CORPORATE.INVALID_APPROVAL_POLICY":
    case "CORPORATE.INVALID_APPROVAL_REQUEST":
      return "Dữ liệu policy hoặc yêu cầu không hợp lệ (422).";
    case "CORPORATE.ORGANIZATION_NOT_FOUND":
    case "CORPORATE.APPROVAL_POLICY_NOT_FOUND":
    case "CORPORATE.APPROVAL_REQUEST_NOT_FOUND":
      return "Không tìm thấy tổ chức, policy hoặc yêu cầu phê duyệt (404).";
    case "AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE":
    case "PARTY.SERVICE_UNAVAILABLE":
      return "Dịch vụ xác thực phụ thuộc tạm thời không khả dụng (503).";
    default:
      break;
  }
  switch (fallback) {
    case "unauthorized":
      return "Phiên đăng nhập hết hạn hoặc thiếu audience corporate-service (401).";
    case "forbidden":
      return "Tài khoản không có quyền truy cập tổ chức này (403).";
    case "configuration_missing":
      return "BFF chưa cấu hình CORPORATE_SERVICE_BASE_URL (503).";
    default:
      return "Không thể hoàn thành thao tác Corporate Approval lúc này.";
  }
}
