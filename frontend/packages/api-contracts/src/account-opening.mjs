const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const ACCOUNT_NUMBER_PATTERN = /^[A-Za-z0-9-]{6,34}$/;
const MASKED_ACCOUNT_PATTERN = /^\*{4}[A-Za-z0-9-]{0,4}$/;
const OPENING_STATUSES = new Set([
  "PENDING_APPROVAL",
  "REJECTED",
  "COMPLETED",
  "CANCELLED",
]);
const OPENING_DECISIONS = new Set(["APPROVE", "REJECT"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isNonEmptyString(value, maxLength) {
  return typeof value === "string" && value.trim().length > 0 && value.trim().length <= maxLength;
}

function isNullableString(value) {
  return value === null || typeof value === "string";
}

export function isUuid(value) {
  return typeof value === "string" && UUID_PATTERN.test(value.trim());
}

export function validateIdempotencyKey(value) {
  if (!isNonEmptyString(value, 128)) return null;
  return value.trim();
}

/**
 * Strictly validates the browser payload for creating an account opening request.
 * Rejects any browser-supplied branchId so the BFF always enforces server-side branch scope.
 */
export function validateCreateAccountOpeningInput(input) {
  if (!isRecord(input)) return null;
  if ("branchId" in input) return null;
  if (!isUuid(input.partyId)) return null;
  if (typeof input.accountNumber !== "string") return null;
  const accountNumber = input.accountNumber.trim();
  if (!ACCOUNT_NUMBER_PATTERN.test(accountNumber)) return null;
  if (!isNonEmptyString(input.kycReference, 128)) return null;
  if (!isNonEmptyString(input.customerRequestReference, 128)) return null;

  let note = null;
  if (input.note !== undefined && input.note !== null) {
    if (typeof input.note !== "string" || input.note.trim().length > 500) return null;
    note = input.note.trim() || null;
  }

  return {
    partyId: input.partyId.trim(),
    accountNumber,
    kycReference: input.kycReference.trim(),
    customerRequestReference: input.customerRequestReference.trim(),
    ...(note ? { note } : {}),
  };
}

export function validateAccountOpeningDecisionInput(input) {
  if (!isRecord(input)) return null;
  if (!OPENING_DECISIONS.has(input.decision)) return null;
  let reason = null;
  if (input.reason !== undefined && input.reason !== null) {
    if (typeof input.reason !== "string" || input.reason.trim().length > 500) return null;
    reason = input.reason.trim() || null;
  }
  if (input.decision === "REJECT" && !reason) return null;
  return {
    decision: input.decision,
    ...(reason ? { reason } : {}),
  };
}

export function validateAccountOpeningListQuery(params) {
  if (!isRecord(params)) return null;
  const pageRaw = params.page ?? "0";
  const sizeRaw = params.size ?? "20";
  const page = Number(pageRaw);
  const size = Number(sizeRaw);
  if (!Number.isInteger(page) || page < 0) return null;
  if (!Number.isInteger(size) || size < 1 || size > 100) return null;

  let status = null;
  if (params.status !== undefined && params.status !== null && params.status !== "") {
    if (typeof params.status !== "string" || !OPENING_STATUSES.has(params.status)) return null;
    status = params.status;
  }
  return { page, size, status };
}

function parseActor(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.userId) || typeof value.actor !== "string") return null;
  return { userId: value.userId, actor: value.actor };
}

function parseDecision(value) {
  if (value === null || value === undefined) return null;
  if (!isRecord(value)) return null;
  if (!OPENING_DECISIONS.has(value.decision)) return null;
  const decidedBy = parseActor(value.decidedBy);
  if (!decidedBy || !isNullableString(value.reason) || typeof value.decidedAt !== "string") {
    return null;
  }
  return {
    decision: value.decision,
    decidedBy,
    reason: value.reason,
    decidedAt: value.decidedAt,
  };
}

export function parseAccountOpeningResponse(payload) {
  if (!isRecord(payload)) return null;
  if (!isUuid(payload.requestId) || !OPENING_STATUSES.has(payload.status)) return null;
  if (!isUuid(payload.partyId) || !isUuid(payload.branchId)) return null;
  if (typeof payload.maskedAccountNumber !== "string" || !MASKED_ACCOUNT_PATTERN.test(payload.maskedAccountNumber)) {
    return null;
  }
  if (payload.accountType !== "PAYMENT" || payload.currency !== "VND") return null;
  if (typeof payload.kycReference !== "string" || typeof payload.customerRequestReference !== "string") {
    return null;
  }
  if (!isNullableString(payload.note)) return null;
  if (payload.accountId !== null && payload.accountId !== undefined && !isUuid(payload.accountId)) {
    return null;
  }
  const initiator = parseActor(payload.initiator);
  if (!initiator) return null;
  const decision = payload.decision === null || payload.decision === undefined
    ? null
    : parseDecision(payload.decision);
  if (payload.decision !== null && payload.decision !== undefined && !decision) return null;
  if (typeof payload.createdAt !== "string" || typeof payload.updatedAt !== "string") return null;

  return {
    requestId: payload.requestId,
    status: payload.status,
    partyId: payload.partyId,
    branchId: payload.branchId,
    maskedAccountNumber: payload.maskedAccountNumber,
    accountType: payload.accountType,
    currency: payload.currency,
    kycReference: payload.kycReference,
    customerRequestReference: payload.customerRequestReference,
    note: payload.note ?? null,
    accountId: payload.accountId ?? null,
    initiator,
    decision,
    createdAt: payload.createdAt,
    updatedAt: payload.updatedAt,
  };
}

export function parseAccountOpeningSummary(payload) {
  if (!isRecord(payload)) return null;
  if (!isUuid(payload.requestId) || !OPENING_STATUSES.has(payload.status)) return null;
  if (!isUuid(payload.partyId) || !isUuid(payload.branchId)) return null;
  if (typeof payload.maskedAccountNumber !== "string" || !MASKED_ACCOUNT_PATTERN.test(payload.maskedAccountNumber)) {
    return null;
  }
  if (payload.accountType !== "PAYMENT" || payload.currency !== "VND") return null;
  if (typeof payload.kycReference !== "string" || typeof payload.customerRequestReference !== "string") {
    return null;
  }
  if (payload.accountId !== null && payload.accountId !== undefined && !isUuid(payload.accountId)) {
    return null;
  }
  if (typeof payload.createdAt !== "string" || typeof payload.updatedAt !== "string") return null;

  return {
    requestId: payload.requestId,
    status: payload.status,
    partyId: payload.partyId,
    branchId: payload.branchId,
    maskedAccountNumber: payload.maskedAccountNumber,
    accountType: payload.accountType,
    currency: payload.currency,
    kycReference: payload.kycReference,
    customerRequestReference: payload.customerRequestReference,
    accountId: payload.accountId ?? null,
    createdAt: payload.createdAt,
    updatedAt: payload.updatedAt,
  };
}

export function parseAccountOpeningListResponse(payload) {
  if (!isRecord(payload) || !Array.isArray(payload.items)) return null;
  if (!Number.isInteger(payload.page) || payload.page < 0) return null;
  if (!Number.isInteger(payload.size) || payload.size < 1 || payload.size > 100) return null;
  if (typeof payload.total !== "number" || !Number.isInteger(payload.total) || payload.total < 0) return null;
  const items = [];
  for (const item of payload.items) {
    const parsed = parseAccountOpeningSummary(item);
    if (!parsed) return null;
    items.push(parsed);
  }
  return { items, page: payload.page, size: payload.size, total: payload.total };
}

export function accountOpeningStatusLabel(status) {
  switch (status) {
    case "PENDING_APPROVAL": return "Chờ phê duyệt";
    case "COMPLETED": return "Đã hoàn tất";
    case "REJECTED": return "Đã từ chối";
    case "CANCELLED": return "Đã hủy";
    default: return status;
  }
}

export function accountOpeningStatusTone(status) {
  switch (status) {
    case "COMPLETED": return "success";
    case "PENDING_APPROVAL": return "warning";
    case "REJECTED": return "danger";
    default: return "neutral";
  }
}

function readProblem(payload) {
  if (!isRecord(payload)) return undefined;
  const problem = {};
  if (typeof payload.code === "string") problem.code = payload.code;
  if (typeof payload.detail === "string") problem.detail = payload.detail;
  if (typeof payload.correlationId === "string") problem.correlationId = payload.correlationId;
  if (typeof payload.retryable === "boolean") problem.retryable = payload.retryable;
  return Object.keys(problem).length > 0 ? problem : undefined;
}

function mapStatusToError(status) {
  if (status === 401) return "unauthorized";
  if (status === 403) return "forbidden";
  if (status === 404) return "not_found";
  if (status === 409) return "conflict";
  if (status === 422) return "business_rejected";
  if (status === 400) return "validation_failed";
  return "unavailable";
}

export function accountOpeningErrorMessage(code, fallbackError) {
  switch (code) {
    case "ACCOUNT_OPENING.REQUEST_NOT_MAKER":
      return "Chỉ người tạo yêu cầu mới được hủy yêu cầu mở tài khoản này.";
    case "ACCOUNT_OPENING.MAKER_CHECKER_VIOLATION":
      return "Bạn không thể tự phê duyệt yêu cầu do chính mình tạo.";
    case "ACCOUNT_OPENING.INVALID_STATE":
      return "Yêu cầu không còn ở trạng thái chờ phê duyệt.";
    case "ACCOUNT_OPENING.PENDING_NUMBER_EXISTS":
      return "Số tài khoản này đang có một yêu cầu mở chờ phê duyệt khác.";
    case "ACCOUNT_OPENING.BRANCH_NOT_ELIGIBLE":
      return "Chi nhánh không tồn tại hoặc không hoạt động.";
    case "ACCOUNT_OPENING.REQUEST_NOT_FOUND":
      return "Không tìm thấy yêu cầu trong phạm vi chi nhánh được cấp.";
    case "ACCOUNT.NUMBER_EXISTS":
      return "Số tài khoản đã tồn tại trong hệ thống. Yêu cầu vẫn giữ trạng thái chờ phê duyệt.";
    case "ACCOUNT.OWNER_NOT_ELIGIBLE":
      return "Khách hàng (Party) phải tồn tại, thuộc loại INDIVIDUAL và đang ACTIVE.";
    case "ACCOUNT.IDEMPOTENCY_CONFLICT":
      return "Idempotency-Key đã được dùng với nội dung khác.";
    case "BRANCH.SERVICE_UNAVAILABLE":
      return "Branch Service chưa sẵn sàng hoặc chưa được cấu hình (fail-closed).";
    case "PARTY.SERVICE_UNAVAILABLE":
      return "Party Service tạm thời không khả dụng.";
    case "AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE":
      return "Identity Service tạm thời không khả dụng.";
    default:
      break;
  }
  switch (fallbackError) {
    case "unauthorized": return "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.";
    case "forbidden": return "Bạn không có quyền thực hiện thao tác này trên chi nhánh hiện tại.";
    case "not_found": return "Không tìm thấy yêu cầu.";
    case "conflict": return "Yêu cầu bị xung đột hoặc trùng lặp.";
    case "business_rejected": return "Yêu cầu bị từ chối theo quy tắc nghiệp vụ.";
    case "validation_failed": return "Dữ liệu đầu vào không hợp lệ.";
    case "configuration_missing": return "BFF chưa cấu hình ACCOUNT_API_BASE_URL hoặc branchId.";
    default: return "Account Service tạm thời không khả dụng. Vui lòng thử lại.";
  }
}

export async function requestAccountOpeningApi(
  url,
  accessToken,
  options = {},
  fetchImpl = fetch,
) {
  const headers = {
    Accept: "application/json, application/problem+json",
    Authorization: `Bearer ${accessToken}`,
    "X-Correlation-Id": options.correlationId ?? crypto.randomUUID(),
  };
  if (options.body !== undefined) headers["Content-Type"] = "application/json";
  if (options.idempotencyKey) headers["Idempotency-Key"] = options.idempotencyKey;

  let response;
  try {
    response = await fetchImpl(url, {
      method: options.method ?? "GET",
      headers,
      ...(options.body === undefined ? {} : { body: JSON.stringify(options.body) }),
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(10_000),
    });
  } catch (error) {
    if (error instanceof TypeError || (error instanceof DOMException && error.name === "TimeoutError")) {
      return { ok: false, status: 503, error: "unavailable" };
    }
    throw error;
  }

  let payload = null;
  try {
    payload = await response.json();
  } catch (error) {
    if (!(error instanceof SyntaxError)) throw error;
  }

  if (!response.ok) {
    const problem = readProblem(payload);
    return {
      ok: false,
      status: response.status,
      error: mapStatusToError(response.status),
      ...(problem ? { problem } : {}),
    };
  }
  return { ok: true, status: response.status, payload };
}

export async function requestAccountOpeningBff(url, options = {}, fetchImpl = fetch) {
  const headers = { Accept: "application/json" };
  if (options.body !== undefined) headers["Content-Type"] = "application/json";
  if (options.idempotencyKey) headers["Idempotency-Key"] = options.idempotencyKey;

  const response = await fetchImpl(url, {
    method: options.method ?? "GET",
    headers,
    ...(options.body === undefined ? {} : { body: JSON.stringify(options.body) }),
    credentials: "same-origin",
    cache: "no-store",
  });

  let payload = null;
  try {
    payload = await response.json();
  } catch (error) {
    if (!(error instanceof SyntaxError)) throw error;
  }

  if (!response.ok) {
    const rawError = isRecord(payload) && typeof payload.error === "string"
      ? payload.error
      : mapStatusToError(response.status);
    const rawProblem = isRecord(payload) && isRecord(payload.problem)
      ? readProblem(payload.problem)
      : undefined;
    return {
      ok: false,
      status: response.status,
      error: rawError,
      ...(rawProblem ? { problem: rawProblem } : {}),
    };
  }
  return { ok: true, status: response.status, payload };
}
