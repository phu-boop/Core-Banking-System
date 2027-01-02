const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const currencyPattern = /^[A-Z]{3}$/;
export const PAYMENT_STATUSES = ["PENDING_SUBMISSION", "UNRESOLVED", "SETTLED", "FAILED"];
export const PAYMENT_OUTCOMES = ["SETTLED", "FAILED", "UNRESOLVED"];
const statusSet = new Set(PAYMENT_STATUSES);
const outcomeSet = new Set(PAYMENT_OUTCOMES);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isPaymentUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

export function validatePaymentOutcomeInput(value) {
  if (!isRecord(value)) return null;
  if (typeof value.outcome !== "string") return null;
  const outcome = value.outcome.trim().toUpperCase();
  if (!outcomeSet.has(outcome)) return null;

  if (typeof value.outcomeSource !== "string") return null;
  const outcomeSource = value.outcomeSource.trim();
  if (!outcomeSource || outcomeSource.length > 120) return null;

  let providerReference;
  if (value.providerReference !== undefined && value.providerReference !== null && value.providerReference !== "") {
    if (typeof value.providerReference !== "string") return null;
    const trimmed = value.providerReference.trim();
    if (trimmed.length > 255) return null;
    if (trimmed) providerReference = trimmed;
  }

  let correlationId;
  if (value.correlationId !== undefined && value.correlationId !== null && value.correlationId !== "") {
    if (typeof value.correlationId !== "string") return null;
    const trimmed = value.correlationId.trim();
    if (trimmed.length > 128) return null;
    if (trimmed) correlationId = trimmed;
  }

  return {
    outcome,
    outcomeSource,
    ...(providerReference ? { providerReference } : {}),
    ...(correlationId ? { correlationId } : {}),
  };
}

export function parsePaymentRecord(value) {
  if (!isRecord(value)) return null;
  if (!isPaymentUuid(value.paymentId) || !isPaymentUuid(value.transferId)) return null;
  if (value.amount === null || value.amount === undefined) return null;
  if (typeof value.currency !== "string" || !currencyPattern.test(value.currency)) return null;
  if (typeof value.destinationReference !== "string") return null;
  if (typeof value.status !== "string" || !statusSet.has(value.status)) return null;
  if (value.providerReference !== null && value.providerReference !== undefined && typeof value.providerReference !== "string") {
    return null;
  }
  if (!isValidTimestamp(value.createdAt) || !isValidTimestamp(value.updatedAt)) return null;

  return {
    paymentId: value.paymentId,
    transferId: value.transferId,
    amount: String(value.amount),
    currency: value.currency,
    destinationReference: value.destinationReference,
    status: value.status,
    providerReference: value.providerReference ?? null,
    correlationId: typeof value.correlationId === "string" ? value.correlationId : "",
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
  };
}

export function paymentStatusLabel(status) {
  switch (status) {
    case "PENDING_SUBMISSION":
      return "Chờ gửi provider";
    case "UNRESOLVED":
      return "Chưa xác định (cần đối soát)";
    case "SETTLED":
      return "Đã quyết toán";
    case "FAILED":
      return "Đã thất bại (đã xác minh)";
    default:
      return status;
  }
}

export function paymentStatusTone(status) {
  switch (status) {
    case "SETTLED":
      return "success";
    case "PENDING_SUBMISSION":
    case "UNRESOLVED":
      return "warning";
    case "FAILED":
      return "danger";
    default:
      return "neutral";
  }
}

export function paymentOpsErrorMessage(status, error, detail) {
  if (status === 401 || error === "unauthorized") {
    return "Phiên đăng nhập hết hạn hoặc thiếu audience payment-service (401).";
  }
  if (status === 403 || error === "forbidden") {
    return detail ?? "Tài khoản thiếu quyền payment:read / payment:reconcile / payment:outcome:record (403).";
  }
  if (status === 404 || error === "not_found") {
    return "Không tìm thấy payment record với UUID này (404).";
  }
  if (status === 409 || error === "conflict") {
    return detail ?? "Kết quả payment đã ở trạng thái cuối (terminal), không thể ghi đè (409).";
  }
  if (status === 503 && error === "configuration_missing") {
    return "BFF chưa cấu hình PAYMENT_SERVICE_BASE_URL (503).";
  }
  if (status === 400 || error === "validation_failed") {
    return detail ?? "Dữ liệu không hợp lệ. Kiểm tra UUID, outcome và outcomeSource (400).";
  }
  if (status === 502 || error === "invalid_response") {
    return "Phản hồi từ Payment Service không hợp lệ (502).";
  }
  return detail ?? "Tạm thời không kết nối được Payment Service (503). Vui lòng thử lại sau.";
}
