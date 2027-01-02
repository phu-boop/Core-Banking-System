import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import {
  parseAccounts,
  parseNotification,
  parseNotifications,
  parsePostedBalance,
  parseRetailTransfer,
} from "@corebank/api-contracts";
import { isSameOriginMutation, isUuid, isValidTransferInput } from "./request-validation.mjs";

const NO_STORE = { "Cache-Control": "private, no-store" };

function jsonResult(body, status = 200) {
  return { status, body, headers: NO_STORE };
}

export function backendErrorBody(result) {
  return result.problem ? { error: result.error, problem: result.problem } : { error: result.error };
}

async function readProblem(response) {
  const contentType = response.headers.get("content-type") ?? "";
  if (!contentType.includes("application/problem+json") && !contentType.includes("application/json")) {
    return undefined;
  }
  try {
    const body = await response.json();
    if (typeof body !== "object" || body === null) return undefined;
    const raw = body;
    if (typeof raw.code !== "string" && typeof raw.type !== "string") return undefined;
    const problem = {};
    if (typeof raw.type === "string") problem.type = raw.type;
    if (typeof raw.code === "string") problem.code = raw.code;
    if (typeof raw.title === "string") problem.title = raw.title;
    if (typeof raw.detail === "string") problem.detail = raw.detail;
    const correlationId = typeof raw.correlationId === "string"
      ? raw.correlationId : response.headers.get("X-Correlation-Id");
    if (correlationId) problem.correlationId = correlationId;
    if (typeof raw.traceId === "string") problem.traceId = raw.traceId;
    if (typeof raw.retryable === "boolean") problem.retryable = raw.retryable;
    return problem;
  } catch (error) {
    if (error instanceof SyntaxError) return undefined;
    throw error;
  }
}

/**
 * @param {{env: Record<string, string | undefined>, fetchImpl: typeof fetch}} config
 * @param {string} service
 * @param {string} path
 * @param {string} accessToken
 * @param {{method?: "GET" | "POST" | "PATCH" | "DELETE", body?: unknown, idempotencyKey?: string}} [options]
 */
export async function callBackendCore({ env, fetchImpl }, service, path, accessToken, options = {}) {
  const configured = env[service];
  if (!configured) return { ok: false, status: 503, error: "configuration_missing" };

  let base;
  try {
    base = validateSecureUrl(configured, service, env.NODE_ENV === "production");
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, status: 503, error: "configuration_invalid" };
    }
    throw error;
  }

  const target = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base);
  const headers = new Headers({
    Accept: "application/json, application/problem+json",
    Authorization: `Bearer ${accessToken}`,
  });
  if (options.body !== undefined) headers.set("Content-Type", "application/json");
  if (options.idempotencyKey) headers.set("Idempotency-Key", options.idempotencyKey);

  let response;
  try {
    response = await fetchImpl(target, {
      method: options.method ?? "GET",
      headers,
      ...(options.body === undefined ? {} : { body: JSON.stringify(options.body) }),
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(10_000),
    });
  } catch (error) {
    if (error instanceof TypeError || (error instanceof DOMException && error.name === "TimeoutError")) {
      return { ok: false, status: 503, error: "unavailable" };
    }
    throw error;
  }

  if (!response.ok) {
    // BFF pass-through: preserve upstream status and RFC 9457 problem identity/extension
    // fields; never swallow or rewrite a domain error into a generic one.
    const status = response.status;
    const error = status === 401 ? "unauthorized"
      : status === 403 ? "forbidden"
        : status === 404 ? "not_found"
          : status === 409 ? "conflict"
            : status === 422 ? "business_rejected"
              : status === 400 ? "validation_failed"
                : "unavailable";
    const problem = await readProblem(response);
    return problem ? { ok: false, status, error, problem } : { ok: false, status, error };
  }

  try {
    return { ok: true, status: response.status, payload: await response.json() };
  } catch (error) {
    if (error instanceof SyntaxError) return { ok: false, status: 502, error: "invalid_response" };
    throw error;
  }
}

export async function accountsInteraction({ getToken, backend }) {
  const token = await getToken();
  if (!token) return jsonResult({ error: "unauthorized" }, 401);
  const result = await backend("ACCOUNT_API_BASE_URL", "/v1/accounts", token);
  if (!result.ok) return jsonResult(backendErrorBody(result), result.status);
  const accounts = parseAccounts(result.payload);
  if (!accounts) return jsonResult({ error: "invalid_response" }, 502);
  return jsonResult({ accounts });
}

export async function balanceInteraction({ getToken, accountId, backend }) {
  if (!isUuid(accountId)) return jsonResult({ error: "not_found" }, 404);
  const token = await getToken();
  if (!token) return jsonResult({ error: "unauthorized" }, 401);
  const result = await backend("ACCOUNT_API_BASE_URL", `/v1/accounts/${accountId}/balance`, token);
  if (!result.ok) return jsonResult(backendErrorBody(result), result.status);
  const balance = parsePostedBalance(result.payload, accountId, "VND");
  if (!balance) return jsonResult({ error: "invalid_response" }, 502);
  return jsonResult(balance);
}

export async function internalTransferInteraction({ getToken, origin, authUrl, getBody, idempotencyKey, branchId, backend }) {
  if (!isSameOriginMutation(origin, authUrl)) return jsonResult({ error: "forbidden" }, 403);
  const token = await getToken();
  if (!token) return jsonResult({ error: "unauthorized" }, 401);

  const key = typeof idempotencyKey === "string" ? idempotencyKey.trim() : "";
  if (!key || key.length > 255) return jsonResult({ error: "validation_failed" }, 400);
  let requestBody;
  try {
    requestBody = await getBody();
  } catch (error) {
    if (error instanceof SyntaxError) return jsonResult({ error: "validation_failed" }, 400);
    throw error;
  }
  if (!isValidTransferInput(requestBody)) return jsonResult({ error: "validation_failed" }, 400);

  if (!branchId || !isUuid(branchId)) return jsonResult({ error: "configuration_missing" }, 503);
  const body = {
    operationType: "INTERNAL",
    sourceAccountId: requestBody.sourceAccountId,
    destinationAccountId: requestBody.destinationAccountId,
    processingBranchId: branchId,
    amount: requestBody.amount,
    currency: "VND",
  };
  const result = await backend("TRANSFER_API_BASE_URL", "/v1/transfers/internal", token, {
    method: "POST",
    body,
    idempotencyKey: key,
  });
  if (!result.ok) return jsonResult(backendErrorBody(result), result.status);
  const transfer = parseRetailTransfer(result.payload);
  if (!transfer) return jsonResult({ error: "invalid_response" }, 502);
  return jsonResult({ transfer }, result.status === 201 ? 201 : 200);
}

export async function internalTransferDetailInteraction({ getToken, transferId, backend }) {
  if (!isUuid(transferId)) return jsonResult({ error: "not_found" }, 404);
  const token = await getToken();
  if (!token) return jsonResult({ error: "unauthorized" }, 401);
  const result = await backend("TRANSFER_API_BASE_URL", `/v1/transfers/internal/${transferId}`, token);
  if (!result.ok) return jsonResult(backendErrorBody(result), result.status);
  const transfer = parseRetailTransfer(result.payload);
  if (!transfer) return jsonResult({ error: "invalid_response" }, 502);
  return jsonResult({ transfer });
}

export async function internalTransferReconcileInteraction({ getToken, transferId, origin, authUrl, backend }) {
  if (!isSameOriginMutation(origin, authUrl)) return jsonResult({ error: "forbidden" }, 403);
  if (!isUuid(transferId)) return jsonResult({ error: "not_found" }, 404);
  const token = await getToken();
  if (!token) return jsonResult({ error: "unauthorized" }, 401);
  const result = await backend("TRANSFER_API_BASE_URL", `/v1/transfers/internal/${transferId}/reconcile`, token, { method: "POST" });
  if (!result.ok) return jsonResult(backendErrorBody(result), result.status);
  const transfer = parseRetailTransfer(result.payload);
  if (!transfer) return jsonResult({ error: "invalid_response" }, 502);
  return jsonResult({ transfer });
}

export async function notificationsInteraction({ getToken, rawLimit, backend }) {
  if (!/^(?:[1-9]\d?|100)$/.test(rawLimit)) return jsonResult({ error: "validation_failed" }, 400);
  const token = await getToken();
  if (!token) return jsonResult({ error: "unauthorized" }, 401);
  const result = await backend("NOTIFICATION_API_BASE_URL", `/v1/notifications?limit=${rawLimit}`, token);
  if (!result.ok) return jsonResult(backendErrorBody(result), result.status);
  const notifications = parseNotifications(result.payload);
  if (!notifications) return jsonResult({ error: "invalid_response" }, 502);
  return jsonResult({ notifications });
}

export async function notificationReadInteraction({ getToken, notificationId, origin, authUrl, backend }) {
  if (!isSameOriginMutation(origin, authUrl)) return jsonResult({ error: "forbidden" }, 403);
  if (!isUuid(notificationId)) return jsonResult({ error: "not_found" }, 404);
  const token = await getToken();
  if (!token) return jsonResult({ error: "unauthorized" }, 401);
  const result = await backend("NOTIFICATION_API_BASE_URL", `/v1/notifications/${notificationId}/read`, token, { method: "POST" });
  if (!result.ok) return jsonResult(backendErrorBody(result), result.status);
  const notification = parseNotification(result.payload);
  if (!notification) return jsonResult({ error: "invalid_response" }, 502);
  return jsonResult({ notification });
}
