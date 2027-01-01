const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const amountPattern = /^(?:0|[1-9]\d{0,14})(?:\.\d{1,4})?$/;
const cashTypes = new Set(["DEPOSIT", "WITHDRAWAL"]);
const cashStatuses = new Set(["PENDING_APPROVAL", "REJECTED", "PROCESSING", "UNKNOWN", "POSTED", "FAILED"]);
const decisions = new Set(["APPROVE", "REJECT"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isCashUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

export function validateCashIdempotencyKey(value) {
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  return trimmed.length >= 1 && trimmed.length <= 128 ? trimmed : null;
}

export function validateCreateCashInput(value) {
  if (!isRecord(value)) return null;
  if ("branchId" in value && value.branchId !== undefined) return null;
  if (!isCashUuid(value.accountId)) return null;
  if (typeof value.amount !== "string" || !amountPattern.test(value.amount.trim())) return null;
  const amount = value.amount.trim();
  if (Number.parseFloat(amount) <= 0) return null;
  const currency = typeof value.currency === "string" ? value.currency.trim().toUpperCase() : "VND";
  if (currency !== "VND") return null;
  let referenceNote;
  if (value.referenceNote !== undefined && value.referenceNote !== null) {
    if (typeof value.referenceNote !== "string") return null;
    const trimmed = value.referenceNote.trim();
    if (trimmed.length > 255) return null;
    if (trimmed.length > 0) referenceNote = trimmed;
  }
  return {
    accountId: value.accountId,
    amount,
    currency: "VND",
    ...(referenceNote ? { referenceNote } : {}),
  };
}

export function validateCashDecisionInput(value) {
  if (!isRecord(value)) return null;
  if (typeof value.decision !== "string" || !decisions.has(value.decision)) return null;
  let reason;
  if (value.reason !== undefined && value.reason !== null) {
    if (typeof value.reason !== "string") return null;
    const trimmed = value.reason.trim();
    if (trimmed.length > 512) return null;
    if (trimmed.length > 0) reason = trimmed;
  }
  if (value.decision === "REJECT" && !reason) return null;
  return { decision: value.decision, ...(reason ? { reason } : {}) };
}

export function parseCashTransaction(value) {
  if (!isRecord(value)) return null;
  if (!isCashUuid(value.transactionId) || !isCashUuid(value.branchId) || !isCashUuid(value.accountId)) return null;
  if (typeof value.operationKey !== "string" || !value.operationKey) return null;
  if (typeof value.maskedAccountNumber !== "string" || !value.maskedAccountNumber.startsWith("****")) return null;
  if (typeof value.type !== "string" || !cashTypes.has(value.type)) return null;
  if (value.amount === null || value.amount === undefined) return null;
  if (typeof value.currency !== "string" || value.currency !== "VND") return null;
  if (typeof value.status !== "string" || !cashStatuses.has(value.status)) return null;
  if (!isValidTimestamp(value.createdAt) || !isValidTimestamp(value.updatedAt)) return null;

  return {
    transactionId: value.transactionId,
    operationKey: value.operationKey,
    branchId: value.branchId,
    drawerId: isCashUuid(value.drawerId) ? value.drawerId : null,
    accountId: value.accountId,
    maskedAccountNumber: value.maskedAccountNumber,
    type: value.type,
    amount: String(value.amount),
    currency: "VND",
    status: value.status,
    makerUserId: isCashUuid(value.makerUserId) ? value.makerUserId : null,
    checkerUserId: isCashUuid(value.checkerUserId) ? value.checkerUserId : null,
    ledgerJournalId: isCashUuid(value.ledgerJournalId) ? value.ledgerJournalId : null,
    referenceNote: typeof value.referenceNote === "string" ? value.referenceNote : null,
    rejectionReason: typeof value.rejectionReason === "string" ? value.rejectionReason : null,
    correlationId: typeof value.correlationId === "string" ? value.correlationId : "",
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
    postedAt: isValidTimestamp(value.postedAt) ? value.postedAt : null,
    receiptId: isCashUuid(value.receiptId) ? value.receiptId : null,
  };
}

export function parseCashPage(value) {
  if (!isRecord(value) || !Array.isArray(value.items)) return null;
  if (!Number.isSafeInteger(value.page) || value.page < 0) return null;
  if (!Number.isSafeInteger(value.size) || value.size < 1) return null;
  if (!Number.isSafeInteger(value.totalElements) || value.totalElements < 0) return null;
  const items = value.items.map(parseCashTransaction);
  if (items.some((item) => item === null)) return null;
  return { items, page: value.page, size: value.size, totalElements: value.totalElements };
}

export function parseCashReceipt(value) {
  if (!isRecord(value)) return null;
  if (!isCashUuid(value.receiptId) || !isCashUuid(value.transactionId) || !isCashUuid(value.branchId)) return null;
  if (typeof value.receiptNumber !== "string" || !value.receiptNumber) return null;
  if (!Number.isSafeInteger(value.reprintCount) || value.reprintCount < 0) return null;
  if (typeof value.snapshotJson !== "string" || !value.snapshotJson) return null;
  if (!isValidTimestamp(value.issuedAt)) return null;
  return {
    receiptId: value.receiptId,
    receiptNumber: value.receiptNumber,
    transactionId: value.transactionId,
    branchId: value.branchId,
    reprintCount: value.reprintCount,
    snapshotJson: value.snapshotJson,
    issuedAt: value.issuedAt,
    copy: Boolean(value.copy),
  };
}

function parseProblem(payload) {
  if (!isRecord(payload)) return undefined;
  const code = typeof payload.code === "string" ? payload.code : undefined;
  const detail = typeof payload.detail === "string" ? payload.detail : undefined;
  const correlationId = typeof payload.correlationId === "string" ? payload.correlationId : undefined;
  if (!code && !detail && !correlationId) return undefined;
  return { ...(code ? { code } : {}), ...(detail ? { detail } : {}), ...(correlationId ? { correlationId } : {}) };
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

export async function requestCashApi(
  url,
  accessToken,
  { method = "GET", body, idempotencyKey, correlationId, fetchImpl = fetch } = {},
) {
  const headers = new Headers({ Accept: "application/json", Authorization: `Bearer ${accessToken}` });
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
    return { ok: false, status: response.status, error: errorKeyFromStatus(response.status), ...(problem ? { problem } : {}) };
  }
  if (!isJson) return { ok: false, status: 502, error: "invalid_response" };
  return { ok: true, status: response.status, payload };
}

export async function requestCashBff(path, { method = "GET", body, idempotencyKey, fetchImpl = fetch } = {}) {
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
    if (isTimeoutError(error)) return { ok: false, status: 503, error: "unavailable" };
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
    const error = isJson && isRecord(payload) && typeof payload.error === "string" ? payload.error : errorKeyFromStatus(response.status);
    const problem = isJson && isRecord(payload) ? parseProblem(payload.problem) : undefined;
    return { ok: false, status: response.status, error, ...(problem ? { problem } : {}) };
  }
  if (!isJson) return { ok: false, status: 502, error: "invalid_response" };
  return { ok: true, status: response.status, payload };
}

export function cashStatusLabel(status) {
  switch (status) {
    case "PENDING_APPROVAL": return "Chờ duyệt vượt hạn mức";
    case "REJECTED": return "Đã từ chối";
    case "PROCESSING": return "Đang ghi sổ";
    case "UNKNOWN": return "Chưa xác định (cần đối soát)";
    case "POSTED": return "Đã ghi sổ";
    case "FAILED": return "Thất bại (Ledger từ chối)";
    default: return status;
  }
}

export function cashStatusTone(status) {
  if (status === "POSTED") return "success";
  if (status === "PENDING_APPROVAL" || status === "PROCESSING" || status === "UNKNOWN") return "warning";
  if (status === "REJECTED" || status === "FAILED") return "danger";
  return "neutral";
}

export function cashErrorMessage(code, fallback, detail) {
  switch (code) {
    case "CASH.DRAWER_CLOSED": return "Chi nhánh chưa có cash drawer OPEN (422).";
    case "CASH.ACCOUNT_INELIGIBLE": return "Tài khoản không đủ điều kiện giao dịch tiền mặt VND (422).";
    case "CASH.MAKER_CHECKER_VIOLATION": return "Người duyệt không được trùng với người lập lệnh (409).";
    case "CASH.IDEMPOTENCY_CONFLICT": return "Idempotency-Key đã được dùng cho payload khác (409).";
    default: break;
  }
  if (fallback === "unauthorized") return "Phiên đăng nhập hết hạn hoặc thiếu audience cash-service (401).";
  if (fallback === "forbidden") return "Tài khoản thiếu quyền cash/receipt tại chi nhánh (403).";
  if (fallback === "configuration_missing") return "BFF chưa cấu hình CASH_SERVICE_BASE_URL hoặc branch scope (503).";
  if (fallback === "unavailable") return "Timeout hoặc dịch vụ tạm gián đoạn (503). Tuyệt đối không tạo lệnh mới — hãy giữ nguyên Idempotency-Key hoặc đối soát.";
  return detail ?? "Không thể thực hiện thao tác tiền mặt lúc này.";
}
