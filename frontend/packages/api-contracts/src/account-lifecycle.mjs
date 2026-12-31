const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const actions = new Set(["BLOCK", "UNBLOCK", "CLOSE"]);
const statuses = new Set(["PENDING_APPROVAL", "COMPLETED", "REJECTED", "CANCELLED"]);
const accountStatuses = new Set(["ACTIVE", "BLOCKED", "CLOSED"]);
const decisions = new Set(["APPROVE", "REJECT"]);
const allowedCreateKeys = new Set(["accountId", "action", "reason"]);
const allowedDecisionKeys = new Set(["decision", "reason"]);
const allowedListQueryKeys = new Set(["status", "page", "size"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

function hasOnlyKeys(obj, allowed) {
  return Object.keys(obj).every((key) => allowed.has(key));
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

export function validateIdempotencyKey(value) {
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  return trimmed.length >= 1 && trimmed.length <= 128 ? trimmed : null;
}

export function validateCreateLifecycleInput(value) {
  if (!isRecord(value) || !hasOnlyKeys(value, allowedCreateKeys)) return null;
  if (!isUuid(value.accountId)) return null;
  if (typeof value.action !== "string" || !actions.has(value.action)) return null;
  if (typeof value.reason !== "string") return null;
  const reason = value.reason.trim();
  if (reason.length < 1 || reason.length > 120) return null;
  return { accountId: value.accountId, action: value.action, reason };
}

export function validateLifecycleDecisionInput(value) {
  if (!isRecord(value) || !hasOnlyKeys(value, allowedDecisionKeys)) return null;
  if (typeof value.decision !== "string" || !decisions.has(value.decision)) return null;
  let reason;
  if (value.reason !== undefined && value.reason !== null) {
    if (typeof value.reason !== "string") return null;
    const trimmed = value.reason.trim();
    if (trimmed.length > 500) return null;
    if (trimmed.length > 0) reason = trimmed;
  }
  if (value.decision === "REJECT" && !reason) return null;
  return { decision: value.decision, ...(reason ? { reason } : {}) };
}

export function validateLifecycleListQuery(query) {
  if (!isRecord(query) || !hasOnlyKeys(query, allowedListQueryKeys)) return null;
  let status;
  if (query.status !== undefined && query.status !== null && query.status !== "") {
    if (typeof query.status !== "string" || !statuses.has(query.status)) return null;
    status = query.status;
  }
  const page = query.page === undefined || query.page === null || query.page === ""
    ? 0
    : Number(query.page);
  const size = query.size === undefined || query.size === null || query.size === ""
    ? 20
    : Number(query.size);
  if (!Number.isSafeInteger(page) || page < 0 || page > 10_000) return null;
  if (!Number.isSafeInteger(size) || size < 1 || size > 100) return null;
  return { ...(status ? { status } : {}), page, size };
}

export function parseLifecycleResponse(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.requestId) || !isUuid(value.accountId) || !isUuid(value.partyId) || !isUuid(value.branchId)) {
    return null;
  }
  if (typeof value.maskedAccountNumber !== "string" || !value.maskedAccountNumber.startsWith("****")) {
    return null;
  }
  if (typeof value.action !== "string" || !actions.has(value.action)) return null;
  if (typeof value.fromStatus !== "string" || !accountStatuses.has(value.fromStatus)) return null;
  if (typeof value.targetStatus !== "string" || !accountStatuses.has(value.targetStatus)) return null;
  if (typeof value.status !== "string" || !statuses.has(value.status)) return null;
  if (typeof value.reason !== "string" || !value.reason.trim()) return null;
  if (!isRecord(value.initiator) || !isUuid(value.initiator.userId)) return null;
  if (typeof value.correlationId !== "string" || !value.correlationId) return null;
  if (!isValidTimestamp(value.createdAt) || !isValidTimestamp(value.updatedAt)) return null;

  let decision = null;
  if (value.decision !== null && value.decision !== undefined) {
    if (!isRecord(value.decision)) return null;
    if (typeof value.decision.decision !== "string" || !decisions.has(value.decision.decision)) return null;
    if (!isUuid(value.decision.decidedByUserId)) return null;
    if (!isValidTimestamp(value.decision.decidedAt)) return null;
    decision = {
      decision: value.decision.decision,
      reason: typeof value.decision.reason === "string" ? value.decision.reason : null,
      decidedByUserId: value.decision.decidedByUserId,
      decidedAt: value.decision.decidedAt,
    };
  }

  return {
    requestId: value.requestId,
    accountId: value.accountId,
    maskedAccountNumber: value.maskedAccountNumber,
    partyId: value.partyId,
    branchId: value.branchId,
    action: value.action,
    fromStatus: value.fromStatus,
    targetStatus: value.targetStatus,
    status: value.status,
    reason: value.reason,
    initiator: { userId: value.initiator.userId },
    decision,
    correlationId: value.correlationId,
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
  };
}

export function parseLifecycleListResponse(value) {
  if (!isRecord(value) || !Array.isArray(value.items)) return null;
  if (
    !Number.isSafeInteger(value.page) ||
    !Number.isSafeInteger(value.size) ||
    !Number.isSafeInteger(value.total) ||
    value.page < 0 ||
    value.size < 1 ||
    value.total < 0
  ) {
    return null;
  }
  const items = value.items.map(parseLifecycleResponse);
  if (items.some((item) => item === null)) return null;
  return { items, page: value.page, size: value.size, total: value.total };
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

export async function requestLifecycleApi(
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
  if (correlationId) headers.set("X-Correlation-Id", correlationId);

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

export async function requestLifecycleBff(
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

export function lifecycleActionLabel(action) {
  switch (action) {
    case "BLOCK":
      return "Khóa tài khoản";
    case "UNBLOCK":
      return "Mở khóa tài khoản";
    case "CLOSE":
      return "Đóng tài khoản";
    default:
      return action;
  }
}

export function lifecycleStatusLabel(status) {
  switch (status) {
    case "PENDING_APPROVAL":
      return "Chờ duyệt";
    case "COMPLETED":
      return "Hoàn tất";
    case "REJECTED":
      return "Đã từ chối";
    case "CANCELLED":
      return "Đã hủy";
    default:
      return status;
  }
}

export function lifecycleStatusTone(status) {
  switch (status) {
    case "COMPLETED":
      return "success";
    case "PENDING_APPROVAL":
      return "warning";
    case "REJECTED":
    case "CANCELLED":
      return "danger";
    default:
      return "neutral";
  }
}

export function lifecycleErrorMessage(code, fallback) {
  switch (code) {
    case "ACCOUNT_OPENING.MAKER_CHECKER_VIOLATION":
      return "Người phê duyệt phải khác người khởi tạo (maker-checker).";
    case "ACCOUNT_LIFECYCLE.PENDING_REQUEST_EXISTS":
      return "Tài khoản đã có yêu cầu vòng đời đang chờ phê duyệt (409).";
    case "ACCOUNT_LIFECYCLE.INVALID_STATE":
      return "Yêu cầu không còn ở trạng thái chờ phê duyệt (409).";
    case "ACCOUNT_LIFECYCLE.REQUEST_NOT_FOUND":
      return "Không tìm thấy yêu cầu (404).";
    case "ACCOUNT.INVALID_TRANSITION":
      return "Trạng thái hiện tại của tài khoản không cho phép thao tác này (409).";
    case "ACCOUNT.NOT_FOUND":
      return "Không tìm thấy tài khoản (404).";
    case "ACCOUNT_OPENING.BRANCH_NOT_ELIGIBLE":
      return "Chi nhánh không tồn tại hoặc không ở trạng thái ACTIVE (422).";
    case "BRANCH.SERVICE_UNAVAILABLE":
      return "Branch Service tạm thời không khả dụng (503).";
    default:
      break;
  }
  switch (fallback) {
    case "unauthorized":
      return "Phiên đăng nhập hết hạn hoặc chưa xác thực (401).";
    case "forbidden":
      return "Tài khoản không có quyền thực hiện thao tác vòng đời tài khoản (403).";
    case "not_found":
      return "Không tìm thấy tài nguyên (404).";
    case "conflict":
      return "Xung đột trạng thái hoặc dữ liệu (409).";
    case "configuration_missing":
      return "BFF chưa được cấu hình ACCOUNT_API_BASE_URL hoặc branch scope (503).";
    default:
      return "Không thể hoàn thành yêu cầu lúc này. Vui lòng thử lại.";
  }
}
