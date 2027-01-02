const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
export const ROLE_ACTIONS = ["ASSIGN_ROLE", "REVOKE_ASSIGNMENT"];
export const ROLE_SCOPES = ["SELF", "ACCOUNT", "BRANCH"];
export const ROLE_REQUEST_STATUSES = ["PENDING_APPROVAL", "APPROVED", "APPLYING", "COMPLETED"];

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isRoleUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

export function validateRoleCommand(value) {
  if (!isRecord(value)) return null;
  if (typeof value.action !== "string" || !ROLE_ACTIONS.includes(value.action)) return null;
  if (!isRoleUuid(value.targetUserId)) return null;
  if (typeof value.reason !== "string" || !value.reason.trim() || value.reason.trim().length > 1024) {
    return null;
  }
  if (
    typeof value.ticketReference !== "string" ||
    !value.ticketReference.trim() ||
    value.ticketReference.trim().length > 1024
  ) return null;

  if (value.action === "ASSIGN_ROLE") {
    if (!isRoleUuid(value.roleVersionId)) return null;
    if (typeof value.scopeType !== "string" || !ROLE_SCOPES.includes(value.scopeType)) return null;
    if (!isRoleUuid(value.scopeId)) return null;
    if (typeof value.validFrom !== "string" || !isValidTimestamp(value.validFrom)) return null;
    let expiresAt;
    if (value.expiresAt !== undefined && value.expiresAt !== null && value.expiresAt !== "") {
      if (typeof value.expiresAt !== "string" || !isValidTimestamp(value.expiresAt)) return null;
      if (Date.parse(value.expiresAt) <= Date.parse(value.validFrom)) return null;
      expiresAt = new Date(value.expiresAt).toISOString();
    }
    return {
      action: "ASSIGN_ROLE",
      targetUserId: value.targetUserId,
      roleVersionId: value.roleVersionId,
      scopeType: value.scopeType,
      scopeId: value.scopeId,
      validFrom: new Date(value.validFrom).toISOString(),
      ...(expiresAt ? { expiresAt } : {}),
      reason: value.reason.trim(),
      ticketReference: value.ticketReference.trim(),
    };
  }

  if (!isRoleUuid(value.assignmentId)) return null;
  return {
    action: "REVOKE_ASSIGNMENT",
    targetUserId: value.targetUserId,
    assignmentId: value.assignmentId,
    reason: value.reason.trim(),
    ticketReference: value.ticketReference.trim(),
  };
}

export function parseRoleRequest(value) {
  if (!isRecord(value)) return null;
  if (!isRoleUuid(value.requestId) || !isRoleUuid(value.targetUserId)) return null;
  if (typeof value.action !== "string" || typeof value.status !== "string") return null;
  if (typeof value.payloadHash !== "string" || !value.payloadHash) return null;
  if (!isValidTimestamp(value.submittedAt)) return null;
  return {
    requestId: value.requestId,
    action: value.action,
    status: value.status,
    payloadHash: value.payloadHash,
    targetUserId: value.targetUserId,
    reason: typeof value.reason === "string" ? value.reason : "",
    ticketReference: typeof value.ticketReference === "string" ? value.ticketReference : "",
    submittedAt: value.submittedAt,
    correlationId: typeof value.correlationId === "string" ? value.correlationId : "",
  };
}

export function parseRoleRequestPage(value) {
  if (!isRecord(value) || !Array.isArray(value.items)) return null;
  if (
    !Number.isSafeInteger(value.page) ||
    !Number.isSafeInteger(value.size) ||
    !Number.isSafeInteger(value.total)
  ) return null;
  const items = value.items.map(parseRoleRequest);
  if (items.some((item) => item === null)) return null;
  return { items, page: value.page, size: value.size, total: value.total };
}

export function parseRolePreview(value) {
  if (!isRecord(value)) return null;
  if (typeof value.action !== "string" || !isRoleUuid(value.targetUserId)) return null;
  if (typeof value.payloadHash !== "string" || !value.payloadHash) return null;
  return {
    action: value.action,
    targetUserId: value.targetUserId,
    targetStatus: typeof value.targetStatus === "string" ? value.targetStatus : "",
    roleVersionId: isRoleUuid(value.roleVersionId) ? value.roleVersionId : null,
    roleCode: typeof value.roleCode === "string" ? value.roleCode : null,
    scopeType: typeof value.scopeType === "string" ? value.scopeType : null,
    scopeId: typeof value.scopeId === "string" ? value.scopeId : null,
    valid: Boolean(value.valid),
    payloadHash: value.payloadHash,
  };
}

export function parseRoleAssignment(value) {
  if (!isRecord(value)) return null;
  if (
    !isRoleUuid(value.assignmentId) ||
    !isRoleUuid(value.userId) ||
    !isRoleUuid(value.roleVersionId)
  ) return null;
  if (typeof value.roleCode !== "string" || !Number.isSafeInteger(value.version)) return null;
  if (typeof value.scopeType !== "string" || typeof value.scopeId !== "string") return null;
  if (typeof value.status !== "string" || !isValidTimestamp(value.validFrom)) return null;
  return {
    assignmentId: value.assignmentId,
    userId: value.userId,
    roleVersionId: value.roleVersionId,
    roleCode: value.roleCode,
    version: value.version,
    scopeType: value.scopeType,
    scopeId: value.scopeId,
    status: value.status,
    validFrom: value.validFrom,
    expiresAt: typeof value.expiresAt === "string" && isValidTimestamp(value.expiresAt)
      ? value.expiresAt
      : null,
  };
}

export function parseRoleAssignmentList(value) {
  if (!Array.isArray(value)) return null;
  const items = value.map(parseRoleAssignment);
  return items.every(Boolean) ? items : null;
}

export function roleRequestStatusTone(status) {
  switch (status) {
    case "COMPLETED":
      return "success";
    case "PENDING_APPROVAL":
    case "APPROVED":
    case "APPLYING":
      return "warning";
    default:
      return "neutral";
  }
}

export function roleRequestStatusLabel(status) {
  switch (status) {
    case "PENDING_APPROVAL":
      return "Chờ duyệt";
    case "APPROVED":
      return "Đã duyệt — chờ apply";
    case "APPLYING":
      return "Đang áp dụng";
    case "COMPLETED":
      return "Hoàn tất";
    default:
      return status;
  }
}

export function roleManagementErrorMessage(status, error, code) {
  if (code === "SEPARATION_OF_DUTIES") {
    return "Vi phạm maker-checker: người duyệt/apply phải khác người lập hoặc người duyệt trước đó (403).";
  }
  if (code === "ROLE_VERSION_NOT_ASSIGNABLE") {
    return "Role version chưa PUBLISHED hoặc có permission chưa ACTIVE (422).";
  }
  if (code === "TARGET_NOT_ACTIVE") {
    return "Target user chưa có Identity mapping đang hoạt động (422).";
  }
  if (code === "SCOPE_MISMATCH") {
    return "Với scope SELF, scopeId phải trùng đúng partyId của user (422).";
  }
  if (code === "ASSIGNMENT_NOT_ACTIVE") {
    return "Role assignment không tồn tại hoặc đã bị thu hồi.";
  }
  if (code === "PAYLOAD_HASH_MISMATCH") {
    return "payloadHash không khớp yêu cầu bất biến đã lưu (409).";
  }
  if (status === 401 || error === "unauthorized") {
    return "Phiên đăng nhập hết hạn (401).";
  }
  if (status === 403 || error === "forbidden") {
    return "Tài khoản thiếu quyền identity-provisioner-cli (operator / approver) hoặc chưa ACTIVE trong Identity (403).";
  }
  if (status === 404 || error === "not_found") {
    return "Không tìm thấy yêu cầu provisioning (404).";
  }
  if (status === 409 || error === "conflict") {
    return "Xung đột trạng thái hoặc Idempotency-Key (409).";
  }
  if (status === 400 || error === "validation_failed") {
    return "Dữ liệu không hợp lệ (400). Kiểm tra UUID, lý do và ticketReference.";
  }
  return "Tạm thời không kết nối được Identity Provisioner (503).";
}
