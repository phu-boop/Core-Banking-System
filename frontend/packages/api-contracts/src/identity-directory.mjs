const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
export const IDENTITY_STATUSES = ["ACTIVE", "DISABLED", "LOCKED"];
const statusSet = new Set(IDENTITY_STATUSES);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isIdentityUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

export function validateAdminUserQuery(query) {
  if (query === undefined || query === null) return { offset: 0, limit: 20 };
  if (!isRecord(query)) return null;

  let userId;
  if (query.userId !== undefined && query.userId !== null && query.userId !== "") {
    if (!isIdentityUuid(query.userId)) return null;
    userId = query.userId;
  }

  let status;
  if (query.status !== undefined && query.status !== null && query.status !== "") {
    if (typeof query.status !== "string" || !statusSet.has(query.status)) return null;
    status = query.status;
  }

  const offset =
    query.offset === undefined || query.offset === null || query.offset === ""
      ? 0
      : Number(query.offset);
  const limit =
    query.limit === undefined || query.limit === null || query.limit === ""
      ? 20
      : Number(query.limit);
  if (!Number.isSafeInteger(offset) || offset < 0 || offset > 10_000) return null;
  if (!Number.isSafeInteger(limit) || limit < 1 || limit > 100) return null;

  return {
    ...(userId ? { userId } : {}),
    ...(status ? { status } : {}),
    offset,
    limit,
  };
}

function parseAssignment(value) {
  if (!isRecord(value)) return null;
  if (typeof value.roleCode !== "string" || typeof value.displayName !== "string") return null;
  if (!Number.isSafeInteger(value.roleVersion)) return null;
  if (typeof value.scopeType !== "string" || typeof value.scopeId !== "string") return null;
  if (typeof value.status !== "string" || typeof value.validFrom !== "string") return null;
  return {
    roleCode: value.roleCode,
    displayName: value.displayName,
    roleVersion: value.roleVersion,
    scopeType: value.scopeType,
    scopeId: value.scopeId,
    status: value.status,
    validFrom: value.validFrom,
    expiresAt: typeof value.expiresAt === "string" ? value.expiresAt : null,
  };
}

export function parseAdminUserDirectory(value) {
  if (!isRecord(value) || !Array.isArray(value.users)) return null;
  if (
    !Number.isSafeInteger(value.total) ||
    !Number.isSafeInteger(value.offset) ||
    !Number.isSafeInteger(value.limit)
  ) return null;
  const users = [];
  for (const item of value.users) {
    if (!isRecord(item) || !isIdentityUuid(item.userId)) return null;
    if (typeof item.status !== "string" || !statusSet.has(item.status)) return null;
    if (item.partyId !== null && item.partyId !== undefined && !isIdentityUuid(item.partyId)) {
      return null;
    }
    if (!Array.isArray(item.assignments)) return null;
    const assignments = item.assignments.map(parseAssignment);
    if (assignments.some((a) => a === null)) return null;
    users.push({
      userId: item.userId,
      status: item.status,
      partyId: item.partyId ?? null,
      assignments,
    });
  }
  return { users, total: value.total, offset: value.offset, limit: value.limit };
}

export function adminUserErrorMessage(status, error) {
  if (status === 401 || error === "unauthorized") {
    return "Phiên đăng nhập hết hạn hoặc thiếu audience identity-service (401).";
  }
  if (status === 403 || error === "forbidden") {
    return "Tài khoản chưa có role identity-service:identity-admin-directory-reader (403).";
  }
  if (status === 503 && error === "configuration_missing") {
    return "BFF chưa cấu hình IDENTITY_SERVICE_BASE_URL (503).";
  }
  if (status === 400 || error === "validation_failed") {
    return "Bộ lọc không hợp lệ (kiểm tra User UUID hoặc trạng thái).";
  }
  if (status === 502 || error === "invalid_response") {
    return "Phản hồi từ Identity Service không hợp lệ (502).";
  }
  return "Tạm thời không kết nối được Identity Service (503).";
}
