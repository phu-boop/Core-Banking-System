const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
export const STAFF_ACCOUNT_STATUSES = ["ACTIVE", "BLOCKED", "CLOSED"];
const statusSet = new Set(STAFF_ACCOUNT_STATUSES);
const allowedQueryKeys = new Set(["partyId", "status", "q", "page", "size"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

export function validateStaffAccountQuery(query) {
  if (query === undefined || query === null) return { page: 0, size: 20 };
  if (!isRecord(query)) return null;
  for (const key of Object.keys(query)) {
    if (!allowedQueryKeys.has(key)) return null;
  }

  let partyId;
  if (query.partyId !== undefined && query.partyId !== null && query.partyId !== "") {
    if (!isUuid(query.partyId)) return null;
    partyId = query.partyId;
  }

  let status;
  if (query.status !== undefined && query.status !== null && query.status !== "") {
    if (typeof query.status !== "string" || !statusSet.has(query.status)) return null;
    status = query.status;
  }

  let q;
  if (query.q !== undefined && query.q !== null && query.q !== "") {
    if (typeof query.q !== "string") return null;
    const trimmed = query.q.trim();
    if (trimmed.length > 64) return null;
    if (trimmed.length > 0) q = trimmed;
  }

  const page =
    query.page === undefined || query.page === null || query.page === ""
      ? 0
      : Number(query.page);
  const size =
    query.size === undefined || query.size === null || query.size === ""
      ? 20
      : Number(query.size);
  if (!Number.isSafeInteger(page) || page < 0 || page > 10_000) return null;
  if (!Number.isSafeInteger(size) || size < 1 || size > 100) return null;

  return {
    ...(partyId ? { partyId } : {}),
    ...(status ? { status } : {}),
    ...(q ? { q } : {}),
    page,
    size,
  };
}

export function parseStaffAccountSummary(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.accountId)) return null;
  if (typeof value.maskedAccountNumber !== "string" || !value.maskedAccountNumber.startsWith("****")) {
    return null;
  }
  if (!isUuid(value.partyId)) return null;
  if (typeof value.accountType !== "string" || !value.accountType.trim()) return null;
  if (typeof value.status !== "string" || !statusSet.has(value.status)) return null;
  if (typeof value.currency !== "string" || !value.currency.trim()) return null;
  if (value.branchId !== null && value.branchId !== undefined && !isUuid(value.branchId)) {
    return null;
  }
  if (!isValidTimestamp(value.createdAt) || !isValidTimestamp(value.updatedAt)) return null;

  return {
    accountId: value.accountId,
    maskedAccountNumber: value.maskedAccountNumber,
    partyId: value.partyId,
    accountType: value.accountType,
    status: value.status,
    currency: value.currency,
    branchId: value.branchId ?? null,
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
  };
}

export function parseStaffAccountList(value) {
  if (!isRecord(value) || !Array.isArray(value.items)) return null;
  if (!isUuid(value.branchId)) return null;
  if (
    !Number.isSafeInteger(value.page) ||
    !Number.isSafeInteger(value.size) ||
    !Number.isSafeInteger(value.total) ||
    value.page < 0 ||
    value.size < 1 ||
    value.total < 0
  ) return null;
  const items = value.items.map(parseStaffAccountSummary);
  if (items.some((item) => item === null)) return null;
  return {
    branchId: value.branchId,
    items,
    page: value.page,
    size: value.size,
    total: value.total,
  };
}

export function staffAccountStatusLabel(status) {
  switch (status) {
    case "ACTIVE":
      return "Hoạt động";
    case "BLOCKED":
      return "Đang khóa";
    case "CLOSED":
      return "Đã đóng";
    default:
      return status;
  }
}

export function staffAccountStatusTone(status) {
  switch (status) {
    case "ACTIVE":
      return "success";
    case "BLOCKED":
      return "warning";
    case "CLOSED":
      return "danger";
    default:
      return "neutral";
  }
}

export function staffAccountErrorMessage(status, error) {
  if (status === 401 || error === "unauthorized") {
    return "Phiên đăng nhập hết hạn (401). Vui lòng đăng nhập lại.";
  }
  if (status === 403 || error === "forbidden") {
    return "Tài khoản chưa có grant account-opening / account-lifecycle trên chi nhánh này (403).";
  }
  if (status === 503 && error === "configuration_missing") {
    return "Chưa cấu hình ACCOUNT_API_BASE_URL hoặc branch scope cho BFF (503).";
  }
  if (status === 400 || error === "validation_failed") {
    return "Tham số tìm kiếm không hợp lệ (kiểm tra Party UUID hoặc từ khóa).";
  }
  if (status === 502 || error === "invalid_response") {
    return "Phản hồi từ Account Service không hợp lệ (502).";
  }
  return "Tạm thời không kết nối được Account Service (503). Vui lòng thử lại sau.";
}
