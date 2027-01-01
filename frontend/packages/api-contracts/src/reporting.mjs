const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const reportTypes = new Set(["ACCOUNT", "TRANSACTION", "AUDIT", "OPERATIONAL"]);
const exportFormats = new Set(["CSV", "JSON"]);
const MAX_RANGE_MS = 31 * 24 * 60 * 60 * 1000;
const MAX_FILTER_LENGTH = 255;

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

function normalizeOptional(value) {
  if (value === null || value === undefined) return undefined;
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  if (trimmed.length === 0) return undefined;
  if (trimmed.length > MAX_FILTER_LENGTH) return null;
  return trimmed;
}

export function normalizeReportType(value) {
  if (typeof value !== "string") return null;
  const normalized = value.trim().toUpperCase();
  return reportTypes.has(normalized) ? normalized : null;
}

function validateDateRange(from, to) {
  if (!isValidTimestamp(from) || !isValidTimestamp(to)) return false;
  const fromMs = Date.parse(from);
  const toMs = Date.parse(to);
  if (toMs < fromMs) return false;
  return toMs - fromMs <= MAX_RANGE_MS;
}

export function validateReportQueryParams(searchParams) {
  const from = searchParams.get("from");
  const to = searchParams.get("to");
  if (!validateDateRange(from, to)) return null;

  const organizationId = normalizeOptional(searchParams.get("organizationId"));
  const accountId = normalizeOptional(searchParams.get("accountId"));
  const branchId = normalizeOptional(searchParams.get("branchId"));
  const channel = normalizeOptional(searchParams.get("channel"));
  if (
    organizationId === null ||
    accountId === null ||
    branchId === null ||
    channel === null
  ) {
    return null;
  }

  let page = 1;
  const rawPage = searchParams.get("page");
  if (rawPage !== null && rawPage.trim() !== "") {
    if (!/^\d+$/.test(rawPage.trim())) return null;
    page = Number.parseInt(rawPage.trim(), 10);
    if (!Number.isSafeInteger(page) || page < 1) return null;
  }

  let pageSize = 50;
  const rawPageSize = searchParams.get("pageSize");
  if (rawPageSize !== null && rawPageSize.trim() !== "") {
    if (!/^\d+$/.test(rawPageSize.trim())) return null;
    pageSize = Number.parseInt(rawPageSize.trim(), 10);
    if (!Number.isSafeInteger(pageSize) || pageSize < 1 || pageSize > 100) return null;
  }

  return {
    ...(organizationId ? { organizationId } : {}),
    ...(accountId ? { accountId } : {}),
    ...(branchId ? { branchId } : {}),
    ...(channel ? { channel } : {}),
    from,
    to,
    page,
    pageSize,
  };
}

export function buildReportQuery(params) {
  const query = new URLSearchParams();
  if (params.organizationId) query.set("organizationId", params.organizationId);
  if (params.accountId) query.set("accountId", params.accountId);
  if (params.branchId) query.set("branchId", params.branchId);
  if (params.channel) query.set("channel", params.channel);
  query.set("from", params.from);
  query.set("to", params.to);
  query.set("page", String(Math.max(1, params.page ?? 1)));
  query.set("pageSize", String(Math.max(1, Math.min(params.pageSize ?? 50, 100))));
  return query.toString();
}

export function validateExportInput(value) {
  if (!isRecord(value)) return null;
  if (typeof value.exportKey !== "string") return null;
  const exportKey = value.exportKey.trim();
  if (exportKey.length < 1 || exportKey.length > 128) return null;
  if (typeof value.format !== "string") return null;
  const format = value.format.trim().toUpperCase();
  if (!exportFormats.has(format)) return null;
  if (!validateDateRange(value.from, value.to)) return null;

  const organizationId = normalizeOptional(value.organizationId);
  const accountId = normalizeOptional(value.accountId);
  const branchId = normalizeOptional(value.branchId);
  const channel = normalizeOptional(value.channel);
  if (
    organizationId === null ||
    accountId === null ||
    branchId === null ||
    channel === null
  ) {
    return null;
  }

  return {
    exportKey,
    format,
    from: value.from,
    to: value.to,
    ...(organizationId ? { organizationId } : {}),
    ...(accountId ? { accountId } : {}),
    ...(branchId ? { branchId } : {}),
    ...(channel ? { channel } : {}),
  };
}

export function parseReportResponse(value) {
  if (!isRecord(value)) return null;
  if (typeof value.reportType !== "string" || !reportTypes.has(value.reportType)) return null;
  if (!Array.isArray(value.rows) || value.rows.some((row) => !isRecord(row))) return null;
  if (!isValidTimestamp(value.generatedAt) || !isValidTimestamp(value.sourceWatermark)) return null;

  return {
    reportType: value.reportType,
    rows: value.rows,
    generatedAt: value.generatedAt,
    sourceWatermark: value.sourceWatermark,
  };
}

export function parseExportJob(value) {
  if (!isRecord(value)) return null;
  if (typeof value.reportJobId !== "string" || !uuidPattern.test(value.reportJobId)) return null;
  if (typeof value.exportKey !== "string" || !value.exportKey) return null;
  if (typeof value.reportType !== "string" || !reportTypes.has(value.reportType)) return null;
  if (typeof value.format !== "string" || !exportFormats.has(value.format)) return null;
  if (typeof value.status !== "string" || !value.status) return null;
  if (!isValidTimestamp(value.createdAt)) return null;

  return {
    reportJobId: value.reportJobId,
    exportKey: value.exportKey,
    reportType: value.reportType,
    format: value.format,
    status: value.status,
    createdAt: value.createdAt,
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
  if (status === 422) return "unprocessable";
  if (status === 502) return "invalid_response";
  return "unavailable";
}

function isTimeoutError(error) {
  return error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError");
}

export async function requestReportingApi(
  url,
  accessToken,
  { method = "GET", body, correlationId, fetchImpl = fetch } = {},
) {
  const headers = new Headers({
    Accept: "application/json",
    Authorization: `Bearer ${accessToken}`,
  });
  if (body !== undefined) headers.set("Content-Type", "application/json");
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

export async function requestReportingBff(path, { method = "GET", body, fetchImpl = fetch } = {}) {
  const headers = new Headers({ Accept: "application/json" });
  if (body !== undefined) headers.set("Content-Type", "application/json");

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

export function reportingErrorMessage(error, detail) {
  switch (error) {
    case "unauthorized":
      return "Phiên đăng nhập hết hạn hoặc thiếu audience reporting-service (401).";
    case "forbidden":
      return "Tài khoản thiếu quyền report:<type>:read hoặc vượt ngoài scope tổ chức/tài khoản/chi nhánh (403).";
    case "configuration_missing":
      return "BFF chưa cấu hình REPORTING_SERVICE_BASE_URL (503).";
    case "validation_failed":
      return detail ?? "Bộ lọc báo cáo không hợp lệ (khoảng thời gian tối đa 31 ngày, định dạng CSV/JSON) (400).";
    case "invalid_response":
      return "Dữ liệu trả về từ Reporting Service không đúng định dạng (502).";
    default:
      return detail ?? "Không thể truy vấn báo cáo lúc này (503).";
  }
}
