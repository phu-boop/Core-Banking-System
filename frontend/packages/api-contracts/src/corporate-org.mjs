const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const codePattern = /^[A-Z][A-Z0-9_]{0,63}$/;

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isCorporateOrgUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

export function validateCreateOrganizationInput(value) {
  if (!isRecord(value) || !isCorporateOrgUuid(value.partyId)) return null;
  return { partyId: value.partyId };
}

export function validateCreateMembershipInput(value) {
  if (!isRecord(value) || !isCorporateOrgUuid(value.userId)) return null;
  if (typeof value.roleCode !== "string") return null;
  const roleCode = value.roleCode.trim().toUpperCase();
  if (!codePattern.test(roleCode)) return null;
  return { userId: value.userId, roleCode };
}

export function validateCreateMandateInput(value) {
  if (!isRecord(value) || typeof value.mandateScope !== "string") return null;
  const mandateScope = value.mandateScope.trim().toUpperCase();
  if (!codePattern.test(mandateScope)) return null;
  return { mandateScope };
}

export function parseOrganization(value) {
  if (!isRecord(value)) return null;
  if (!isCorporateOrgUuid(value.organizationId) || !isCorporateOrgUuid(value.partyId)) return null;
  if (typeof value.status !== "string" || !value.status) return null;
  if (!isValidTimestamp(value.createdAt) || !isValidTimestamp(value.updatedAt)) return null;
  return {
    organizationId: value.organizationId,
    partyId: value.partyId,
    status: value.status,
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
  };
}

export function parseOrganizationList(value) {
  if (!Array.isArray(value)) return null;
  const items = value.map(parseOrganization);
  return items.every(Boolean) ? items : null;
}

export function parseMembership(value) {
  if (!isRecord(value)) return null;
  if (
    !isCorporateOrgUuid(value.membershipId) ||
    !isCorporateOrgUuid(value.organizationId) ||
    !isCorporateOrgUuid(value.userId)
  ) return null;
  if (typeof value.roleCode !== "string" || !value.roleCode) return null;
  if (typeof value.status !== "string" || !value.status) return null;
  if (!isValidTimestamp(value.createdAt) || !isValidTimestamp(value.updatedAt)) return null;
  return {
    membershipId: value.membershipId,
    organizationId: value.organizationId,
    userId: value.userId,
    roleCode: value.roleCode,
    status: value.status,
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
  };
}

export function parseMembershipList(value) {
  if (!Array.isArray(value)) return null;
  const items = value.map(parseMembership);
  return items.every(Boolean) ? items : null;
}

export function parseMandate(value) {
  if (!isRecord(value)) return null;
  if (!isCorporateOrgUuid(value.mandateId) || !isCorporateOrgUuid(value.membershipId)) return null;
  if (typeof value.mandateScope !== "string" || !value.mandateScope) return null;
  if (typeof value.status !== "string" || !value.status) return null;
  if (!isValidTimestamp(value.createdAt) || !isValidTimestamp(value.updatedAt)) return null;
  return {
    mandateId: value.mandateId,
    membershipId: value.membershipId,
    mandateScope: value.mandateScope,
    status: value.status,
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
  };
}

export function parseMandateList(value) {
  if (!Array.isArray(value)) return null;
  const items = value.map(parseMandate);
  return items.every(Boolean) ? items : null;
}

export function corporateOrgErrorMessage(status, error, detail) {
  if (status === 401 || error === "unauthorized") {
    return "Phiên đăng nhập hết hạn hoặc thiếu audience corporate-service (401).";
  }
  if (status === 403 || error === "forbidden") {
    return detail ?? "Tài khoản không có quyền quản trị tổ chức / thành viên doanh nghiệp (403).";
  }
  if (status === 404 || error === "not_found") {
    return "Không tìm thấy tổ chức hoặc membership (404).";
  }
  if (status === 409 || error === "conflict") {
    return detail ?? "Dữ liệu đã tồn tại hoặc xung đột trạng thái (409).";
  }
  if (status === 400 || error === "validation_failed") {
    return detail ?? "Dữ liệu không hợp lệ (kiểm tra UUID và mã IN HOA_GẠCH_DƯỚI).";
  }
  if (status === 503 && error === "configuration_missing") {
    return "BFF chưa cấu hình CORPORATE_SERVICE_BASE_URL (503).";
  }
  return detail ?? "Tạm thời không kết nối được Corporate Service (503). Vui lòng thử lại.";
}
