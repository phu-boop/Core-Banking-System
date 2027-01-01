const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const amountPattern = /^(?:0|[1-9]\d{0,14})(?:\.\d{1,4})?$/;
const currencyPattern = /^[A-Z]{3}$/;
const operationTypes = new Set(["CORPORATE_OUTBOUND", "INTERBANK"]);
const transferStatuses = new Set([
  "ACCEPTED",
  "PROCESSING",
  "UNKNOWN",
  "SETTLED",
  "FAILED",
  "PENDING_APPROVAL",
  "APPROVED",
  "REJECTED",
  "EXECUTION_REQUESTED",
  "PENDING_INTERBANK",
  "UNRESOLVED_INTERBANK",
  "INTERBANK_SETTLED",
  "INTERBANK_FAILED",
]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isTransferUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

function isPositiveAmount(value) {
  if (typeof value !== "string" || !amountPattern.test(value)) return false;
  return Number.parseFloat(value) > 0;
}

export function validateCorporateTransferIdempotencyKey(value) {
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  return trimmed.length >= 1 && trimmed.length <= 128 ? trimmed : null;
}

export function validateCorporateTransferInput(value) {
  if (!isRecord(value)) return null;
  if (!isTransferUuid(value.organizationId)) return null;
  if (typeof value.operationType !== "string") return null;
  const operationType = value.operationType.trim().toUpperCase();
  if (!operationTypes.has(operationType)) return null;
  if (typeof value.operationReference !== "string") return null;
  const operationReference = value.operationReference.trim();
  if (operationReference.length === 0 || operationReference.length > 255) return null;
  if (typeof value.amount !== "string") return null;
  const amount = value.amount.trim();
  if (!isPositiveAmount(amount)) return null;
  if (typeof value.currency !== "string") return null;
  const currency = value.currency.trim().toUpperCase();
  if (!currencyPattern.test(currency)) return null;
  if (operationType === "INTERBANK" && currency !== "VND") return null;

  return {
    organizationId: value.organizationId,
    operationType,
    operationReference,
    amount,
    currency,
  };
}

export function parseCorporateTransfer(value) {
  if (!isRecord(value)) return null;
  if (!isTransferUuid(value.transferId) || !isTransferUuid(value.organizationId)) return null;
  if (typeof value.operationType !== "string" || !value.operationType) return null;
  if (typeof value.operationReference !== "string" || !value.operationReference) return null;
  if (value.amount === null || value.amount === undefined) return null;
  const amount = String(value.amount);
  if (typeof value.currency !== "string" || !currencyPattern.test(value.currency)) return null;
  if (value.approvalRequestId !== null && value.approvalRequestId !== undefined && !isTransferUuid(value.approvalRequestId)) {
    return null;
  }
  if (value.approvalPolicyVersion !== null && value.approvalPolicyVersion !== undefined && !Number.isSafeInteger(value.approvalPolicyVersion)) {
    return null;
  }
  if (typeof value.status !== "string" || !transferStatuses.has(value.status)) return null;
  if (value.paymentRequestId !== null && value.paymentRequestId !== undefined && !isTransferUuid(value.paymentRequestId)) {
    return null;
  }
  if (!isValidTimestamp(value.createdAt) || !isValidTimestamp(value.updatedAt)) return null;

  return {
    transferId: value.transferId,
    organizationId: value.organizationId,
    operationType: value.operationType,
    operationReference: value.operationReference,
    amount,
    currency: value.currency,
    approvalRequestId: value.approvalRequestId ?? null,
    approvalPolicyVersion: value.approvalPolicyVersion ?? null,
    approvalStatus: typeof value.approvalStatus === "string" ? value.approvalStatus : null,
    status: value.status,
    makerSubject: typeof value.makerSubject === "string" ? value.makerSubject : "",
    correlationId: typeof value.correlationId === "string" ? value.correlationId : "",
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
    paymentRequestId: value.paymentRequestId ?? null,
    paymentStatus: typeof value.paymentStatus === "string" ? value.paymentStatus : null,
  };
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

export async function requestCorporateTransferApi(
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

export async function requestCorporateTransferBff(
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

export function corporateTransferStatusLabel(status) {
  switch (status) {
    case "PENDING_APPROVAL":
      return "Chờ duyệt doanh nghiệp";
    case "APPROVED":
      return "Đã phê duyệt";
    case "REJECTED":
      return "Đã từ chối";
    case "EXECUTION_REQUESTED":
      return "Đã yêu cầu thực thi";
    case "PENDING_INTERBANK":
      return "Đang chờ liên ngân hàng";
    case "UNRESOLVED_INTERBANK":
      return "Chưa xác định (cần đối soát)";
    case "INTERBANK_SETTLED":
      return "Liên ngân hàng hoàn tất";
    case "INTERBANK_FAILED":
      return "Liên ngân hàng thất bại (đã xác minh)";
    default:
      return status;
  }
}

export function corporateTransferStatusTone(status) {
  switch (status) {
    case "APPROVED":
    case "SETTLED":
    case "INTERBANK_SETTLED":
      return "success";
    case "PENDING_APPROVAL":
    case "PENDING_INTERBANK":
    case "UNRESOLVED_INTERBANK":
    case "UNKNOWN":
    case "PROCESSING":
      return "warning";
    case "REJECTED":
    case "FAILED":
    case "INTERBANK_FAILED":
      return "danger";
    default:
      return "neutral";
  }
}

export function corporateTransferErrorMessage(code, fallback, detail) {
  if (fallback === "unauthorized") {
    return "Phiên đăng nhập hết hạn hoặc thiếu audience transfer-service / payment-service (401).";
  }
  if (fallback === "forbidden") {
    return detail ?? "Tài khoản không có quyền tổ chức hoặc thiếu role transfer/payment cần thiết (403).";
  }
  if (fallback === "conflict") {
    return detail ?? "Idempotency-Key xung đột payload hoặc trạng thái giao dịch không hợp lệ (409).";
  }
  if (fallback === "not_found") {
    return "Không tìm thấy giao dịch doanh nghiệp/liên ngân hàng (404).";
  }
  if (fallback === "configuration_missing") {
    return "BFF chưa cấu hình TRANSFER_API_BASE_URL (503).";
  }
  if (fallback === "validation_failed") {
    return detail ?? "Dữ liệu không hợp lệ. Lưu ý chuyển khoản INTERBANK chỉ hỗ trợ VND (400).";
  }
  if (fallback === "unavailable") {
    return "Không nhận được phản hồi kịp thời (503). Tuyệt đối không tạo lệnh mới — hãy thử lại cùng Idempotency-Key hoặc tra cứu trạng thái.";
  }
  return detail ?? (code ? `Lỗi nghiệp vụ: ${code}` : "Không thể xử lý giao dịch doanh nghiệp/liên ngân hàng lúc này.");
}
