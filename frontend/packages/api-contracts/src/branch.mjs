const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const branchCodePattern = /^[A-Za-z0-9][A-Za-z0-9_-]{0,31}$/;
const branchStatuses = new Set(["ACTIVE", "INACTIVE"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isBranchUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

export function validateCreateBranchInput(value) {
  if (!isRecord(value)) return null;
  if (typeof value.code !== "string" || typeof value.name !== "string") return null;
  const code = value.code.trim();
  const name = value.name.trim();
  if (!branchCodePattern.test(code)) return null;
  if (name.length === 0 || name.length > 120) return null;
  return { code: code.toUpperCase(), name };
}

export function validateBranchListParams(searchParams) {
  const rawStatus = searchParams.get("status");
  let status;
  if (rawStatus !== null && rawStatus.trim() !== "") {
    const normalized = rawStatus.trim().toUpperCase();
    if (!branchStatuses.has(normalized)) return null;
    status = normalized;
  }

  let page = 0;
  const rawPage = searchParams.get("page");
  if (rawPage !== null && rawPage.trim() !== "") {
    if (!/^\d+$/.test(rawPage.trim())) return null;
    page = Number.parseInt(rawPage.trim(), 10);
    if (!Number.isSafeInteger(page) || page < 0) return null;
  }

  let size = 20;
  const rawSize = searchParams.get("size");
  if (rawSize !== null && rawSize.trim() !== "") {
    if (!/^\d+$/.test(rawSize.trim())) return null;
    size = Number.parseInt(rawSize.trim(), 10);
    if (!Number.isSafeInteger(size) || size < 1 || size > 100) return null;
  }

  return { ...(status ? { status } : {}), page, size };
}

export function buildBranchListQuery(params) {
  const query = new URLSearchParams();
  if (params.status) query.set("status", params.status);
  query.set("page", String(Math.max(0, params.page ?? 0)));
  query.set("size", String(Math.max(1, Math.min(params.size ?? 20, 100))));
  return query.toString();
}

export function parseBranch(value) {
  if (!isRecord(value)) return null;
  if (!isBranchUuid(value.branchId)) return null;
  if (typeof value.code !== "string" || !value.code) return null;
  if (typeof value.name !== "string" || !value.name) return null;
  if (typeof value.status !== "string" || !branchStatuses.has(value.status)) return null;
  if (!isValidTimestamp(value.createdAt) || !isValidTimestamp(value.updatedAt)) return null;

  return {
    branchId: value.branchId,
    code: value.code,
    name: value.name,
    status: value.status,
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
  };
}

export function parseBranchPage(value) {
  if (!isRecord(value)) return null;
  if (!Array.isArray(value.items)) return null;
  if (!Number.isSafeInteger(value.page) || value.page < 0) return null;
  if (!Number.isSafeInteger(value.size) || value.size < 1) return null;
  if (!Number.isSafeInteger(value.totalElements) || value.totalElements < 0) return null;
  const items = value.items.map(parseBranch);
  if (items.some((item) => item === null)) return null;
  return {
    items,
    page: value.page,
    size: value.size,
    totalElements: value.totalElements,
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

export async function requestBranchApi(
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

export async function requestBranchBff(path, { method = "GET", body, fetchImpl = fetch } = {}) {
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

export function branchStatusTone(status) {
  return status === "ACTIVE" ? "success" : "neutral";
}

export function branchErrorMessage(code, fallback) {
  switch (code) {
    case "BRANCH.CODE_EXISTS":
      return "Mã chi nhánh đã tồn tại trong danh mục (409).";
    case "BRANCH.INVALID_BRANCH":
      return "Mã chi nhánh (1–32 ký tự chữ/số/-/_) hoặc tên chi nhánh (≤120 ký tự) không hợp lệ (422).";
    case "BRANCH.NOT_FOUND":
      return "Không tìm thấy chi nhánh hoặc nằm ngoài phạm vi được cấp quyền (404).";
    case "AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE":
      return "Dịch vụ Identity tạm thời không khả dụng để xác minh quyền chi nhánh (503).";
    default:
      break;
  }
  switch (fallback) {
    case "unauthorized":
      return "Phiên đăng nhập hết hạn hoặc token thiếu audience branch-service (401).";
    case "forbidden":
      return "Tài khoản chưa có quyền branch:read hoặc role branch-service:branch-catalog-admin (403).";
    case "configuration_missing":
      return "BFF chưa cấu hình BRANCH_SERVICE_BASE_URL (503).";
    case "validation_failed":
      return "Dữ liệu lọc hoặc tạo chi nhánh không hợp lệ (400).";
    default:
      return "Không thể thao tác danh mục chi nhánh lúc này (503).";
  }
}
