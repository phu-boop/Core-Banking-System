const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const MAX_FILTER_LENGTH = 255;
const DEFAULT_LIMIT = 100;
const MAX_LIMIT = 200;

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

function normalizeOptionalFilter(value) {
  if (value === null || value === undefined) return undefined;
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  if (trimmed.length === 0) return undefined;
  if (trimmed.length > MAX_FILTER_LENGTH) return null;
  return trimmed;
}

export function validateAuditSearchParams(searchParams) {
  const actorId = normalizeOptionalFilter(searchParams.get("actorId"));
  const resourceType = normalizeOptionalFilter(searchParams.get("resourceType"));
  const resourceId = normalizeOptionalFilter(searchParams.get("resourceId"));
  const organizationId = normalizeOptionalFilter(searchParams.get("organizationId"));
  const branchId = normalizeOptionalFilter(searchParams.get("branchId"));
  if (
    actorId === null ||
    resourceType === null ||
    resourceId === null ||
    organizationId === null ||
    branchId === null
  ) {
    return null;
  }

  let limit = DEFAULT_LIMIT;
  const rawLimit = searchParams.get("limit");
  if (rawLimit !== null && rawLimit.trim() !== "") {
    if (!/^\d+$/.test(rawLimit.trim())) return null;
    const parsed = Number.parseInt(rawLimit.trim(), 10);
    if (!Number.isSafeInteger(parsed) || parsed < 1) return null;
    limit = Math.min(parsed, MAX_LIMIT);
  }

  return {
    ...(actorId ? { actorId } : {}),
    ...(resourceType ? { resourceType } : {}),
    ...(resourceId ? { resourceId } : {}),
    ...(organizationId ? { organizationId } : {}),
    ...(branchId ? { branchId } : {}),
    limit,
  };
}

export function buildAuditSearchQuery(params) {
  const query = new URLSearchParams();
  if (params.actorId) query.set("actorId", params.actorId);
  if (params.resourceType) query.set("resourceType", params.resourceType);
  if (params.resourceId) query.set("resourceId", params.resourceId);
  if (params.organizationId) query.set("organizationId", params.organizationId);
  if (params.branchId) query.set("branchId", params.branchId);
  query.set("limit", String(Math.max(1, Math.min(params.limit ?? DEFAULT_LIMIT, MAX_LIMIT))));
  return query.toString();
}

export function parseAuditRecord(value) {
  if (!isRecord(value)) return null;
  if (typeof value.auditRecordId !== "string" || !uuidPattern.test(value.auditRecordId)) return null;
  if (typeof value.eventId !== "string" || !value.eventId) return null;
  if (typeof value.actorId !== "string" || !value.actorId) return null;
  if (typeof value.channel !== "string" || !value.channel) return null;
  if (typeof value.action !== "string" || !value.action) return null;
  if (typeof value.resourceType !== "string" || !value.resourceType) return null;
  if (typeof value.resourceId !== "string" || !value.resourceId) return null;
  if (value.organizationId !== null && value.organizationId !== undefined && typeof value.organizationId !== "string") {
    return null;
  }
  if (value.branchId !== null && value.branchId !== undefined && typeof value.branchId !== "string") {
    return null;
  }
  if (typeof value.result !== "string" || !value.result) return null;
  if (typeof value.correlationId !== "string" || !value.correlationId) return null;
  if (!isValidTimestamp(value.occurredAt) || !isValidTimestamp(value.recordedAt)) return null;

  return {
    auditRecordId: value.auditRecordId,
    eventId: value.eventId,
    actorId: value.actorId,
    channel: value.channel,
    action: value.action,
    resourceType: value.resourceType,
    resourceId: value.resourceId,
    organizationId: value.organizationId ?? null,
    branchId: value.branchId ?? null,
    result: value.result,
    correlationId: value.correlationId,
    occurredAt: value.occurredAt,
    recordedAt: value.recordedAt,
  };
}

export function parseAuditRecordList(value) {
  if (!Array.isArray(value)) return null;
  const items = value.map(parseAuditRecord);
  return items.some((item) => item === null) ? null : items;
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
  if (status === 502) return "invalid_response";
  return "unavailable";
}

function isTimeoutError(error) {
  return error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError");
}

export async function requestAuditApi(url, accessToken, { correlationId, fetchImpl = fetch } = {}) {
  const headers = new Headers({
    Accept: "application/json",
    Authorization: `Bearer ${accessToken}`,
  });
  if (correlationId) headers.set("X-Correlation-ID", correlationId);

  let response;
  try {
    response = await fetchImpl(url, {
      method: "GET",
      headers,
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

export async function requestAuditBff(path, { fetchImpl = fetch } = {}) {
  let response;
  try {
    response = await fetchImpl(path, {
      method: "GET",
      headers: { Accept: "application/json" },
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

export function auditResultTone(result) {
  const normalized = String(result ?? "").toUpperCase();
  if (normalized === "SUCCESS" || normalized === "ALLOWED" || normalized === "OK") return "success";
  if (normalized === "FAILED" || normalized === "DENIED" || normalized === "REJECTED") return "danger";
  if (normalized === "PENDING" || normalized === "UNRESOLVED") return "warning";
  return "neutral";
}

export function auditErrorMessage(error, detail) {
  switch (error) {
    case "unauthorized":
      return "Phiên đăng nhập hết hạn hoặc token thiếu audience audit-service (401).";
    case "forbidden":
      return "Tài khoản chưa được cấp quyền audit:read trên audit-service (403).";
    case "configuration_missing":
      return "BFF chưa cấu hình AUDIT_SERVICE_BASE_URL (503).";
    case "validation_failed":
      return detail ?? "Tham số lọc không hợp lệ (400).";
    case "invalid_response":
      return "Dữ liệu trả về từ Audit Service không đúng định dạng (502).";
    default:
      return detail ?? "Không thể tra cứu bản ghi audit lúc này (503).";
  }
}
