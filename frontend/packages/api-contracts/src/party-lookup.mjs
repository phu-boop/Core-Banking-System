const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const partyTypes = new Set(["INDIVIDUAL", "ORGANIZATION"]);
const partyStatuses = new Set(["ACTIVE", "INACTIVE"]);
const allowedQueryKeys = new Set(["q", "partyType", "status", "limit"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

export function validatePartyLookupQuery(query) {
  if (!isRecord(query)) return null;
  for (const key of Object.keys(query)) {
    if (!allowedQueryKeys.has(key)) return null;
  }

  let q;
  if (query.q !== undefined && query.q !== null && query.q !== "") {
    if (typeof query.q !== "string") return null;
    const trimmed = query.q.trim();
    if (trimmed.length > 100) return null;
    if (trimmed.length > 0) q = trimmed;
  }

  let partyType;
  if (query.partyType !== undefined && query.partyType !== null && query.partyType !== "") {
    if (typeof query.partyType !== "string" || !partyTypes.has(query.partyType)) return null;
    partyType = query.partyType;
  }

  let status;
  if (query.status !== undefined && query.status !== null && query.status !== "") {
    if (typeof query.status !== "string" || !partyStatuses.has(query.status)) return null;
    status = query.status;
  }

  const limit =
    query.limit === undefined || query.limit === null || query.limit === ""
      ? 20
      : Number(query.limit);
  if (!Number.isSafeInteger(limit) || limit < 1 || limit > 50) return null;

  return {
    ...(q ? { q } : {}),
    ...(partyType ? { partyType } : {}),
    ...(status ? { status } : {}),
    limit,
  };
}

export function parsePartySummary(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.partyId)) return null;
  if (typeof value.partyType !== "string" || !partyTypes.has(value.partyType)) return null;
  if (typeof value.status !== "string" || !partyStatuses.has(value.status)) return null;
  if (typeof value.displayName !== "string" || !value.displayName.trim()) return null;
  if (!isUuid(value.managingBranchId)) return null;
  if (!isValidTimestamp(value.createdAt)) return null;
  return {
    partyId: value.partyId,
    partyType: value.partyType,
    status: value.status,
    displayName: value.displayName,
    managingBranchId: value.managingBranchId,
    createdAt: value.createdAt,
  };
}

export function parsePartyLookupResponse(value) {
  if (!isRecord(value) || !Array.isArray(value.items)) return null;
  if (!isUuid(value.branchId)) return null;
  if (!Number.isSafeInteger(value.total) || value.total < 0) return null;
  const items = value.items.map(parsePartySummary);
  if (items.some((item) => item === null)) return null;
  return {
    branchId: value.branchId,
    items,
    total: value.total,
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
  if (status === 401) return "unauthorized";
  if (status === 403) return "forbidden";
  if (status === 400) return "validation_failed";
  if (status === 422) return "unprocessable";
  if (status === 502) return "invalid_response";
  return "unavailable";
}

function isTimeoutError(error) {
  return error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError");
}

export async function requestPartyLookupApi(
  url,
  accessToken,
  { correlationId, fetchImpl = fetch } = {},
) {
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
      signal: AbortSignal.timeout(8_000),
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

export async function requestPartyLookupBff(path, fetchImpl = fetch) {
  let response;
  try {
    response = await fetchImpl(path, {
      method: "GET",
      headers: { Accept: "application/json" },
      credentials: "same-origin",
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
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
    return {
      ok: false,
      status: response.status,
      error,
      ...(problem ? { problem } : {}),
    };
  }
  if (!isJson) {
    return { ok: false, status: 502, error: "invalid_response" };
  }
  return { ok: true, status: response.status, payload };
}

export function partyLookupErrorMessage(error) {
  switch (error) {
    case "unauthorized":
      return "Phiên đăng nhập hết hạn (401).";
    case "forbidden":
      return "Tài khoản chưa có quyền tra cứu khách hàng trong chi nhánh (party:lookup).";
    case "configuration_missing":
      return "Chưa cấu hình PARTY_SERVICE_BASE_URL hoặc branch scope cho BFF (503).";
    case "validation_failed":
    case "unprocessable":
      return "Từ khóa tra cứu không hợp lệ.";
    case "invalid_response":
      return "Phản hồi từ Party Service không hợp lệ (502).";
    default:
      return "Không thể tra cứu khách hàng lúc này (Party Service tạm không khả dụng). Bạn vẫn có thể nhập Party ID thủ công.";
  }
}
