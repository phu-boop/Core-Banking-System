const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const statuses = new Set([
  "PENDING_APPROVAL",
  "PENDING_OTP_VERIFICATION",
  "APPROVED",
  "PARTIAL",
  "READY_TO_ACTIVATE",
  "COMPLETED",
  "REJECTED",
  "CANCELLED",
  "EXPIRED",
]);
const requestTypes = new Set(["NEW_CUSTOMER", "LINK_EXISTING_PARTY"]);
const responseRequestTypes = new Set([
  "NEW_CUSTOMER",
  "LINK_EXISTING_PARTY",
  "SELF_REGISTRATION",
]);
const decisions = new Set(["APPROVE", "REJECT"]);
const bffErrors = new Set([
  "unauthorized",
  "forbidden",
  "not_found",
  "conflict",
  "unprocessable",
  "validation_failed",
  "unavailable",
  "configuration_missing",
  "invalid_response",
]);
const allowedCreateKeys = new Set([
  "requestType",
  "partyId",
  "username",
  "email",
  "firstName",
  "lastName",
  "party",
  "kycReference",
  "customerRequestReference",
  "initialRoleVersionId",
  "note",
]);
const allowedPartyKeys = new Set(["partyType", "displayName", "individualProfile"]);
const allowedProfileKeys = new Set(["firstName", "lastName", "dateOfBirth", "nationalIdHash"]);
const allowedDecisionKeys = new Set(["decision", "reason"]);
const allowedActivateKeys = new Set(["activationReference", "note"]);
const allowedListQueryKeys = new Set(["status", "page", "size"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function hasOnlyKeys(value, allowedKeys) {
  return Object.keys(value).every((key) => allowedKeys.has(key));
}

function trimmedText(value) {
  return typeof value === "string" ? value.trim() : "";
}

function optionalTrimmedText(value, maxLength) {
  if (value === undefined || value === null) return { ok: true, value: undefined };
  if (typeof value !== "string") return { ok: false };
  const trimmed = value.trim();
  if (!trimmed) return { ok: true, value: undefined };
  if (trimmed.length > maxLength) return { ok: false };
  return { ok: true, value: trimmed };
}

function isValidIsoDate(value) {
  if (typeof value !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const parsed = new Date(`${value}T00:00:00Z`);
  return !Number.isNaN(parsed.getTime()) && parsed.toISOString().slice(0, 10) === value;
}

function isValidTimestamp(value) {
  return typeof value === "string" && !Number.isNaN(Date.parse(value));
}

export function isUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

export function isProvisioningStatus(value) {
  return typeof value === "string" && statuses.has(value);
}

/**
 * Validate the browser-supplied create payload.
 * branchId is never accepted from the browser; the BFF injects the configured branch.
 */
export function validateCreateRequestInput(value) {
  if (!isRecord(value)) return null;
  if (!hasOnlyKeys(value, allowedCreateKeys)) return null;
  if (
    typeof value.requestType !== "string" ||
    !responseRequestTypes.has(value.requestType)
  ) {
    return null;
  }

  const username = trimmedText(value.username);
  const email = trimmedText(value.email);
  const kycReference = trimmedText(value.kycReference);
  const customerRequestReference = trimmedText(value.customerRequestReference);
  if (!username || username.length > 255) return null;
  if (!email || email.length > 320 || !email.includes("@")) return null;
  if (!kycReference || kycReference.length > 128) return null;
  if (!customerRequestReference || customerRequestReference.length > 128) return null;

  const note = optionalTrimmedText(value.note, 500);
  const firstName = optionalTrimmedText(value.firstName, 120);
  const lastName = optionalTrimmedText(value.lastName, 120);
  if (!note.ok || !firstName.ok || !lastName.ok) return null;

  const normalized = {
    requestType: value.requestType,
    username,
    email,
    kycReference,
    customerRequestReference,
    ...(firstName.value ? { firstName: firstName.value } : {}),
    ...(lastName.value ? { lastName: lastName.value } : {}),
    ...(note.value ? { note: note.value } : {}),
  };

  if (
    value.initialRoleVersionId !== undefined &&
    value.initialRoleVersionId !== null &&
    value.initialRoleVersionId !== ""
  ) {
    if (!isUuid(value.initialRoleVersionId)) return null;
    normalized.initialRoleVersionId = value.initialRoleVersionId;
  }

  if (value.requestType === "LINK_EXISTING_PARTY") {
    if (!isUuid(value.partyId)) return null;
    if (value.party !== undefined && value.party !== null) return null;
    normalized.partyId = value.partyId;
    return normalized;
  }

  if (value.partyId !== undefined && value.partyId !== null && value.partyId !== "") return null;
  if (!isRecord(value.party)) return null;
  if (!hasOnlyKeys(value.party, allowedPartyKeys)) return null;
  if (value.party.partyType !== "INDIVIDUAL") return null;
  const displayName = trimmedText(value.party.displayName);
  if (!displayName || displayName.length > 200) return null;
  if (!isRecord(value.party.individualProfile)) return null;
  const profile = value.party.individualProfile;
  if (!hasOnlyKeys(profile, allowedProfileKeys)) return null;
  const profileFirstName = trimmedText(profile.firstName);
  const profileLastName = trimmedText(profile.lastName);
  if (!profileFirstName || profileFirstName.length > 120) return null;
  if (!profileLastName || profileLastName.length > 120) return null;
  if (!isValidIsoDate(profile.dateOfBirth)) return null;

  let nationalIdHash;
  if (
    profile.nationalIdHash !== undefined &&
    profile.nationalIdHash !== null &&
    profile.nationalIdHash !== ""
  ) {
    if (
      typeof profile.nationalIdHash !== "string" ||
      profile.nationalIdHash.trim().length < 32 ||
      profile.nationalIdHash.trim().length > 256
    ) {
      return null;
    }
    nationalIdHash = profile.nationalIdHash.trim();
  }

  normalized.firstName = normalized.firstName ?? profileFirstName;
  normalized.lastName = normalized.lastName ?? profileLastName;
  normalized.party = {
    partyType: "INDIVIDUAL",
    displayName,
    individualProfile: {
      firstName: profileFirstName,
      lastName: profileLastName,
      dateOfBirth: profile.dateOfBirth,
      ...(nationalIdHash ? { nationalIdHash } : {}),
    },
  };
  return normalized;
}

export function validateDecisionInput(value) {
  if (!isRecord(value)) return null;
  if (!hasOnlyKeys(value, allowedDecisionKeys)) return null;
  if (typeof value.decision !== "string" || !decisions.has(value.decision)) return null;
  const reason = optionalTrimmedText(value.reason, 500);
  if (!reason.ok) return null;
  if (value.decision === "REJECT" && !reason.value) return null;
  return {
    decision: value.decision,
    ...(reason.value ? { reason: reason.value } : {}),
  };
}

export function validateActivateInput(value) {
  if (!isRecord(value)) return null;
  if (!hasOnlyKeys(value, allowedActivateKeys)) return null;
  const activationReference = trimmedText(value.activationReference);
  if (!activationReference || activationReference.length > 128) return null;
  const note = optionalTrimmedText(value.note, 500);
  if (!note.ok) return null;
  return {
    activationReference,
    ...(note.value ? { note: note.value } : {}),
  };
}

export function validateIdempotencyKey(value) {
  if (typeof value !== "string") return null;
  const normalized = value.trim();
  if (!normalized || normalized.length > 128) return null;
  return normalized;
}

export function validateListQuery(query) {
  if (query === undefined || query === null) return { page: 0, size: 20 };
  if (!isRecord(query)) return null;
  if (!hasOnlyKeys(query, allowedListQueryKeys)) return null;

  const rawStatus = query.status;
  let status;
  if (rawStatus !== undefined && rawStatus !== null && rawStatus !== "") {
    if (typeof rawStatus !== "string" || !statuses.has(rawStatus)) return null;
    status = rawStatus;
  }

  const page = query.page === undefined || query.page === null || query.page === ""
    ? 0
    : Number(query.page);
  const size = query.size === undefined || query.size === null || query.size === ""
    ? 20
    : Number(query.size);
  if (!Number.isSafeInteger(page) || page < 0 || page > 10_000) return null;
  if (!Number.isSafeInteger(size) || size < 1 || size > 100) return null;
  return {
    ...(status ? { status } : {}),
    page,
    size,
  };
}

export function parseProvisioningResponse(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.requestId)) return null;
  if (
    typeof value.requestType !== "string" ||
    !responseRequestTypes.has(value.requestType)
  ) {
    return null;
  }
  if (!isProvisioningStatus(value.status)) return null;
  if (!isUuid(value.branchId)) return null;
  if (typeof value.username !== "string" || typeof value.email !== "string") return null;
  if (
    typeof value.kycReference !== "string" ||
    typeof value.customerRequestReference !== "string"
  ) {
    return null;
  }
  if (!isValidTimestamp(value.createdAt) || !isValidTimestamp(value.updatedAt)) return null;
  for (const key of ["partyId", "targetUserId", "keycloakUserId"]) {
    if (value[key] !== null && value[key] !== undefined && !isUuid(value[key])) return null;
  }
  for (const key of ["appliedAt", "activatedAt"]) {
    if (
      value[key] !== null &&
      value[key] !== undefined &&
      !isValidTimestamp(value[key])
    ) {
      return null;
    }
  }

  let decision = null;
  if (value.decision !== null && value.decision !== undefined) {
    if (!isRecord(value.decision)) return null;
    if (value.decision.decision !== "APPROVE" && value.decision.decision !== "REJECT") {
      return null;
    }
    if (!isValidTimestamp(value.decision.decidedAt)) return null;
    decision = {
      decision: value.decision.decision,
      reason: typeof value.decision.reason === "string" ? value.decision.reason : null,
      decidedAt: value.decision.decidedAt,
    };
  }

  return {
    requestId: value.requestId,
    requestType: value.requestType,
    status: value.status,
    branchId: value.branchId,
    partyId: value.partyId ?? null,
    keycloakUserId: value.keycloakUserId ?? null,
    username: value.username,
    email: value.email,
    kycReference: value.kycReference,
    customerRequestReference: value.customerRequestReference,
    decision,
    appliedAt: value.appliedAt ?? null,
    activatedAt: value.activatedAt ?? null,
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
  };
}

export function parseProvisioningListResponse(value) {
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
  const items = value.items.map(parseProvisioningResponse);
  if (items.some((item) => item === null)) return null;
  return { items, page: value.page, size: value.size, total: value.total };
}

function parseAssignableRoleVersion(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.roleVersionId)) return null;
  const roleCode = trimmedText(value.roleCode);
  const displayName = trimmedText(value.displayName);
  const category = trimmedText(value.category);
  if (!roleCode || !displayName || !category) return null;
  if (!Number.isSafeInteger(value.version) || value.version < 1) return null;
  if (value.status !== "PUBLISHED") return null;
  return {
    roleVersionId: value.roleVersionId,
    roleCode,
    displayName,
    category,
    version: value.version,
    status: "PUBLISHED",
  };
}

export function parseRoleVersionOptions(value) {
  if (!isRecord(value) || !Array.isArray(value.items)) return null;
  const items = value.items.map(parseAssignableRoleVersion);
  if (items.some((item) => item === null)) return null;
  return { items };
}

export function maskUsername(username) {
  if (typeof username !== "string") return "";
  if (username.includes("***")) return username;
  const visible = username.length <= 2 ? 1 : 2;
  return `${username.slice(0, visible)}***`;
}

export function maskEmail(email) {
  if (typeof email !== "string") return "";
  if (email.includes("***") || !email.includes("@")) return email;
  const at = email.indexOf("@");
  if (at <= 0) return `***${email.slice(at)}`;
  return `${email.charAt(0)}***${email.slice(at)}`;
}

export function sanitizeProvisioningResponse(request) {
  return {
    requestId: request.requestId,
    requestType: request.requestType,
    status: request.status,
    branchId: request.branchId,
    partyId: request.partyId,
    keycloakUserId: request.keycloakUserId,
    username: maskUsername(request.username),
    email: maskEmail(request.email),
    kycReference: request.kycReference,
    customerRequestReference: request.customerRequestReference,
    decision: request.decision
      ? {
          decision: request.decision.decision,
          reason: request.decision.reason,
          decidedAt: request.decision.decidedAt,
        }
      : null,
    appliedAt: request.appliedAt,
    activatedAt: request.activatedAt,
    createdAt: request.createdAt,
    updatedAt: request.updatedAt,
  };
}

export function sanitizeProvisioningList(response) {
  return {
    items: response.items.map(sanitizeProvisioningResponse),
    page: response.page,
    size: response.size,
    total: response.total,
  };
}

export function validErrorCode(value) {
  return typeof value === "string" && /^[A-Z][A-Z0-9_]{1,63}$/.test(value);
}

export function upstreamError(status, payload) {
  const code = isRecord(payload) && validErrorCode(payload.code) ? payload.code : undefined;
  const base = (error, mappedStatus) => ({
    ok: false,
    status: mappedStatus,
    error,
    ...(code ? { code } : {}),
  });
  if (status === 400) return base("validation_failed", status);
  if (status === 401) return base("unauthorized", status);
  if (status === 403) return base("forbidden", status);
  if (status === 404) return base("not_found", status);
  if (status === 409) return base("conflict", status);
  if (status === 422) return base("unprocessable", status);
  if (status === 503) return base("unavailable", status);
  return base("invalid_response", 502);
}

export function parseBffError(status, payload) {
  if (isRecord(payload) && typeof payload.error === "string" && bffErrors.has(payload.error)) {
    const code = validErrorCode(payload.code) ? payload.code : undefined;
    return { status, error: payload.error, ...(code ? { code } : {}) };
  }
  const fallback = upstreamError(status, payload);
  return {
    status: fallback.status,
    error: fallback.error,
    ...(fallback.code ? { code: fallback.code } : {}),
  };
}

function isTimeoutError(error) {
  return error instanceof TypeError ||
    (error instanceof DOMException && error.name === "TimeoutError");
}

export async function requestProvisioningApi(
  url,
  accessToken,
  { method = "GET", body, idempotencyKey } = {},
  request = fetch,
) {
  const headers = {
    Accept: "application/json",
    Authorization: `Bearer ${accessToken}`,
    "X-Correlation-ID": crypto.randomUUID(),
  };
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (idempotencyKey) headers["Idempotency-Key"] = idempotencyKey;

  let response;
  try {
    response = await request(url, {
      method,
      headers,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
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
  let payloadIsJson = true;
  try {
    payload = await response.json();
  } catch (error) {
    if (error instanceof SyntaxError) {
      payloadIsJson = false;
    } else if (error instanceof TypeError) {
      return { ok: false, status: 502, error: "invalid_response" };
    } else if (isTimeoutError(error)) {
      return { ok: false, status: 503, error: "unavailable" };
    } else {
      throw error;
    }
  }

  if (!response.ok) {
    return upstreamError(response.status, payloadIsJson ? payload : null);
  }
  if (!payloadIsJson) {
    return { ok: false, status: 502, error: "invalid_response" };
  }
  return { ok: true, status: response.status, payload };
}

export async function requestProvisioningBff(
  path,
  { method = "GET", body, idempotencyKey } = {},
  request = fetch,
) {
  const headers = new Headers({ Accept: "application/json" });
  if (body !== undefined) headers.set("Content-Type", "application/json");
  if (idempotencyKey) headers.set("Idempotency-Key", idempotencyKey);

  let response;
  try {
    response = await request(path, {
      method,
      headers,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      credentials: "same-origin",
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(12_000),
    });
  } catch (error) {
    if (isTimeoutError(error)) {
      return { ok: false, status: 503, error: "unavailable" };
    }
    throw error;
  }

  let payload = null;
  let payloadIsJson = true;
  try {
    payload = await response.json();
  } catch (error) {
    if (error instanceof SyntaxError) {
      payloadIsJson = false;
    } else if (error instanceof TypeError) {
      return { ok: false, status: 502, error: "invalid_response" };
    } else if (isTimeoutError(error)) {
      return { ok: false, status: 503, error: "unavailable" };
    } else {
      throw error;
    }
  }

  if (!response.ok) {
    return { ok: false, ...parseBffError(response.status, payloadIsJson ? payload : null) };
  }
  if (!payloadIsJson) {
    return { ok: false, status: 502, error: "invalid_response" };
  }
  return { ok: true, status: response.status, payload };
}

export function describeProvisioningError(error, code) {
  if (code) {
    switch (code) {
      case "GRANT_REQUIRED":
        return "Tài khoản chưa có grant phù hợp trên chi nhánh này (403).";
      case "IDENTITY_NOT_ACTIVE":
        return "Người dùng chưa có Identity mapping đang hoạt động (403).";
      case "SEPARATION_OF_DUTIES":
        return "Người thực hiện phải khác người tạo hoặc người duyệt yêu cầu (maker-checker).";
      case "USERNAME_CONFLICT":
      case "EMAIL_CONFLICT":
      case "CUSTOMER_REF_CONFLICT":
        return "Đã tồn tại yêu cầu trùng username, email hoặc mã tham chiếu khách hàng.";
      case "IDEMPOTENCY_CONFLICT":
        return "Idempotency-Key đã được dùng cho nội dung khác. Kiểm tra lại dữ liệu trước khi gửi lại.";
      case "REQUEST_NOT_PENDING":
        return "Yêu cầu không còn ở trạng thái chờ duyệt.";
      case "REQUEST_NOT_MAKER":
        return "Chỉ người tạo yêu cầu mới được hủy yêu cầu này.";
      case "REQUEST_NOT_APPROVED":
        return "Yêu cầu phải được duyệt trước khi apply.";
      case "REQUEST_NOT_READY":
        return "Yêu cầu phải ở trạng thái sẵn sàng kích hoạt trước khi activate.";
      case "PAYLOAD_HASH_MISMATCH":
        return "Dữ liệu hiện tại không khớp payload hash đã lưu của yêu cầu.";
      case "INVALID_PARTY_TYPE":
        return "Chỉ hỗ trợ Party loại INDIVIDUAL trong giai đoạn này (422).";
      case "KEYCLOAK_USER_MISSING":
        return "Chưa có Keycloak user reference; hãy hoàn tất apply trước.";
      case "KEYCLOAK_USER_ALREADY_ENABLED":
        return "Keycloak user đã được kích hoạt trước đó.";
      case "KEYCLOAK_UPDATE_PASSWORD_MISSING":
        return "Keycloak user không còn yêu cầu UPDATE_PASSWORD; không thể kích hoạt tự động.";
      case "PARTY_INFO_MISSING":
      case "PARTY_DATA_INVALID":
        return "Dữ liệu Party của yêu cầu thiếu hoặc không hợp lệ.";
      case "MAPPING_CONFLICT":
        return "Đã tồn tại Identity mapping cho Keycloak user này.";
      case "ROLE_ASSIGNMENT_FAILED":
        return "Không thể gán role ban đầu; yêu cầu cần được operator xử lý lại.";
      default:
        break;
    }
  }
  switch (error) {
    case "unauthorized":
      return "Phiên đăng nhập hết hạn hoặc chưa xác thực (401). Vui lòng đăng nhập lại.";
    case "forbidden":
      return "Bạn không đủ quyền thực hiện thao tác này (403).";
    case "not_found":
      return "Không tìm thấy yêu cầu provisioning (404).";
    case "conflict":
      return "Xung đột trạng thái hoặc dữ liệu (409). Tải lại yêu cầu để xem trạng thái mới nhất.";
    case "unprocessable":
      return "Backend từ chối dữ liệu theo quy tắc nghiệp vụ (422).";
    case "validation_failed":
      return "Dữ liệu gửi lên không hợp lệ (400). Kiểm tra lại các trường bắt buộc.";
    case "configuration_missing":
      return "BFF chưa được cấu hình Identity Provisioner hoặc branch scope (503).";
    case "unavailable":
      return "Không kết nối được Identity Provisioner hoặc dịch vụ phụ thuộc (503). Thử lại sau.";
    case "invalid_response":
      return "Không thể xác nhận phản hồi từ Identity Provisioner (502).";
    default:
      return "Thao tác chưa thành công. Vui lòng thử lại.";
  }
}

export function provisioningStatusTone(status) {
  switch (status) {
    case "COMPLETED":
      return "success";
    case "PENDING_APPROVAL":
    case "PENDING_OTP_VERIFICATION":
    case "APPROVED":
    case "READY_TO_ACTIVATE":
      return "warning";
    case "PARTIAL":
    case "REJECTED":
    case "CANCELLED":
    case "EXPIRED":
      return "danger";
    default:
      return "neutral";
  }
}

export function provisioningStatusLabel(status) {
  switch (status) {
    case "PENDING_APPROVAL":
      return "Chờ duyệt";
    case "PENDING_OTP_VERIFICATION":
      return "Chờ xác thực OTP";
    case "APPROVED":
      return "Đã duyệt — chờ apply";
    case "PARTIAL":
      return "Lỗi một phần — cần xử lý lại";
    case "READY_TO_ACTIVATE":
      return "Sẵn sàng kích hoạt";
    case "COMPLETED":
      return "Hoàn tất";
    case "REJECTED":
      return "Đã từ chối";
    case "CANCELLED":
      return "Đã hủy";
    case "EXPIRED":
      return "Hết hạn";
    default:
      return status;
  }
}

export function provisioningRequestTypeLabel(requestType) {
  switch (requestType) {
    case "NEW_CUSTOMER":
      return "Khách hàng mới";
    case "LINK_EXISTING_PARTY":
      return "Liên kết Party có sẵn";
    case "SELF_REGISTRATION":
      return "Khách hàng tự đăng ký";
    default:
      return requestType;
  }
}
