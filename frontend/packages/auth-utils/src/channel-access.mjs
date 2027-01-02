import { InvalidSecureUrlError, validateSecureUrl } from "./secure-url.mjs";

export const TELLER_REQUIRED_GRANTS = Object.freeze([
  "user-provisioning:request",
  "account-opening:request",
  "account-lifecycle:request",
  "cash:deposit",
  "cash:withdrawal",
]);

export const ADMIN_REQUIRED_GRANTS = Object.freeze([
  "user-provisioning:approve",
  "account-opening:approve",
  "account-lifecycle:approve",
  "cash:approve",
  "branch:admin",
  "transfer-policy:manage",
  "system:admin",
  "approval-policy:manage",
]);

export const STAFF_ONLY_GRANTS = Object.freeze([
  ...new Set([
    ...TELLER_REQUIRED_GRANTS,
    ...ADMIN_REQUIRED_GRANTS,
    "user-provisioning:read",
    "account-opening:read",
    "account-lifecycle:read",
    "cash:read",
  ]),
]);

export const CUSTOMER_SELF_GRANTS = Object.freeze([
  "account:read",
  "account:create",
  "transfer:submit",
]);

const TELLER_GRANT_SET = new Set(TELLER_REQUIRED_GRANTS);
const ADMIN_GRANT_SET = new Set(ADMIN_REQUIRED_GRANTS);
const STAFF_GRANT_SET = new Set(STAFF_ONLY_GRANTS);
const CUSTOMER_GRANT_SET = new Set(CUSTOMER_SELF_GRANTS);

const ADMIN_EXACT_CLIENT_ROLES = Object.freeze({
  "identity-provisioner-cli": Object.freeze(["operator", "approver"]),
  "audit-service": Object.freeze(["audit:read"]),
  "branch-service": Object.freeze(["branch-catalog-admin"]),
  "identity-service": Object.freeze(["identity-admin-directory-reader"]),
});

function readResourceAccess(accessToken) {
  if (typeof accessToken !== "string") return null;
  const parts = accessToken.split(".");
  if (parts.length !== 3 || !parts[1]) return null;
  try {
    const payload = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
    if (!payload || typeof payload !== "object" || Array.isArray(payload)) return null;
    if (!payload.resource_access || typeof payload.resource_access !== "object") return null;
    return payload.resource_access;
  } catch {
    return null;
  }
}

function hasAdminKeycloakRole(accessToken) {
  const resourceAccess = readResourceAccess(accessToken);
  if (!resourceAccess) return false;
  for (const [clientId, allowedRoles] of Object.entries(ADMIN_EXACT_CLIENT_ROLES)) {
    const roles = resourceAccess[clientId]?.roles;
    if (Array.isArray(roles) && roles.some((role) => allowedRoles.includes(role))) {
      return true;
    }
  }
  const reportingRoles = resourceAccess["reporting-service"]?.roles;
  if (
    Array.isArray(reportingRoles)
    && reportingRoles.some((role) => typeof role === "string" && role.startsWith("report:") && role.endsWith(":read"))
  ) {
    return true;
  }
  return false;
}

function normalizeGrants(grants) {
  if (!Array.isArray(grants)) return [];
  return grants.filter(
    (grant) =>
      grant !== null
      && typeof grant === "object"
      && typeof grant.permission === "string"
      && typeof grant.scopeType === "string",
  );
}

export function evaluateChannelAccess(channel, { grants = [], accessToken } = {}) {
  const normalized = normalizeGrants(grants);

  if (channel === "teller") {
    const allowed = normalized.some(
      (grant) => grant.scopeType === "BRANCH" && TELLER_GRANT_SET.has(grant.permission),
    );
    return allowed ? { allowed: true } : { allowed: false, reason: "wrong_channel" };
  }

  if (channel === "admin") {
    const hasGrant = normalized.some((grant) => ADMIN_GRANT_SET.has(grant.permission));
    const allowed = hasGrant || hasAdminKeycloakRole(accessToken);
    return allowed ? { allowed: true } : { allowed: false, reason: "wrong_channel" };
  }

  if (channel === "internet") {
    const hasStaffGrant = normalized.some((grant) => STAFF_GRANT_SET.has(grant.permission));
    const hasCustomerGrant = normalized.some(
      (grant) =>
        (grant.scopeType === "SELF" || grant.scopeType === "ACCOUNT")
        && CUSTOMER_GRANT_SET.has(grant.permission),
    );
    if (hasStaffGrant && !hasCustomerGrant) {
      return { allowed: false, reason: "wrong_channel" };
    }
    return { allowed: true };
  }

  throw new TypeError(`Unsupported channel: ${String(channel)}`);
}

export async function verifyChannelAccess({
  channel,
  identityBaseUrl,
  accessToken,
  isProduction = process.env.NODE_ENV === "production",
  fetchImpl = fetch,
  timeoutMs = 5_000,
}) {
  if (typeof accessToken !== "string" || !accessToken) {
    return { allowed: false, reason: "identity_not_active" };
  }

  if (typeof identityBaseUrl !== "string" || !identityBaseUrl.trim()) {
    return channel === "internet"
      ? { allowed: true }
      : { allowed: false, reason: "identity_unavailable" };
  }

  let base;
  try {
    base = validateSecureUrl(identityBaseUrl, "IDENTITY_SERVICE_BASE_URL", isProduction);
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return channel === "internet"
        ? { allowed: true }
        : { allowed: false, reason: "identity_unavailable" };
    }
    throw error;
  }

  const endpoint = new URL(`${base.pathname.replace(/\/+$/, "")}/v1/identity/me`, base.origin);
  let response;
  try {
    response = await fetchImpl(endpoint.toString(), {
      method: "GET",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        Accept: "application/json",
      },
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(timeoutMs),
    });
  } catch {
    return channel === "internet"
      ? { allowed: true }
      : { allowed: false, reason: "identity_unavailable" };
  }

  if (response.status === 401 || response.status === 403) {
    // Keep newly registered/unmapped users able to reach Internet Banking's setup notice;
    // staff portals strictly fail closed.
    return channel === "internet"
      ? { allowed: true }
      : { allowed: false, reason: "identity_not_active" };
  }

  if (!response.ok) {
    return channel === "internet"
      ? { allowed: true }
      : { allowed: false, reason: "identity_unavailable" };
  }

  let payload;
  try {
    payload = await response.json();
  } catch {
    return channel === "internet"
      ? { allowed: true }
      : { allowed: false, reason: "identity_unavailable" };
  }

  return evaluateChannelAccess(channel, {
    grants: payload?.grants,
    accessToken,
  });
}

export function channelDeniedCopy(channel, reason) {
  const portalName =
    channel === "admin"
      ? "Admin Portal"
      : channel === "teller"
        ? "Teller Portal"
        : "Internet Banking";

  if (reason === "wrong_channel") {
    return {
      title: `Tài khoản không thuộc ${portalName}`,
      description:
        channel === "admin"
          ? "Chỉ tài khoản Quản trị / Branch Manager / IAM Operator mới được phép truy cập Admin Portal. Tài khoản Khách hàng vui lòng dùng Internet Banking (:3000), Giao dịch viên vui lòng dùng Teller Portal (:3002)."
          : channel === "teller"
            ? "Chỉ tài khoản Giao dịch viên (Teller) được gán quyền chi nhánh mới được phép truy cập Teller Portal. Tài khoản Quản trị vui lòng dùng Admin Portal (:3001), Khách hàng vui lòng dùng Internet Banking (:3000)."
            : "Tài khoản nhân viên nội bộ (Admin / Teller) không được dùng để truy cập Internet Banking khách hàng. Vui lòng dùng Admin Portal (:3001) hoặc Teller Portal (:3002).",
    };
  }

  if (reason === "identity_not_active") {
    return {
      title: "Tài khoản chưa được kích hoạt cho kênh này",
      description: `Identity Service từ chối xác thực tài khoản trên ${portalName}. Vui lòng đăng nhập bằng tài khoản nhân viên hợp lệ hoặc liên hệ quản trị viên.`,
    };
  }

  if (reason === "identity_unavailable") {
    return {
      title: "Chưa thể xác minh quyền truy cập",
      description:
        "Identity Service tạm thời không phản hồi nên hệ thống chặn đăng nhập theo nguyên tắc an toàn (fail-closed). Vui lòng thử lại sau.",
    };
  }

  return {
    title: "Không đủ quyền truy cập",
    description:
      "Yêu cầu bị từ chối theo quyền truy cập hiện có. Liên hệ quản trị viên nếu bạn cần quyền này.",
  };
}
