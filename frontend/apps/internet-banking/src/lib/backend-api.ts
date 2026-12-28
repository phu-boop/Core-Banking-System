import "server-only";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { isSameOriginMutation, isUuid, isValidTransferInput } from "@/lib/request-validation.mjs";

export type BackendProblem = {
  type?: string;
  code?: string;
  title?: string;
  detail?: string;
  correlationId?: string;
  traceId?: string;
  retryable?: boolean;
};

export type BackendResult =
  | { ok: true; status: number; payload: unknown }
  | { ok: false; status: number; error: string; problem?: BackendProblem };

type BackendService = "ACCOUNT_API_BASE_URL" | "TRANSFER_API_BASE_URL" | "NOTIFICATION_API_BASE_URL";

export { isUuid, isValidTransferInput };

export async function callBackend(
  service: BackendService,
  path: string,
  accessToken: string,
  options: { method?: "GET" | "POST"; body?: unknown; idempotencyKey?: string } = {},
): Promise<BackendResult> {
  const configured = process.env[service];
  if (!configured) return { ok: false, status: 503, error: "configuration_missing" };

  let base: URL;
  try {
    base = validateSecureUrl(configured, service, process.env.NODE_ENV === "production");
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, status: 503, error: "configuration_invalid" };
    }
    throw error;
  }

  base.pathname = `${base.pathname.replace(/\/+$/, "")}${path}`;
  const headers = new Headers({
    Accept: "application/json, application/problem+json",
    Authorization: `Bearer ${accessToken}`,
  });
  if (options.body !== undefined) headers.set("Content-Type", "application/json");
  if (options.idempotencyKey) headers.set("Idempotency-Key", options.idempotencyKey);

  let response: Response;
  try {
    response = await fetch(base, {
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
    return { ok: true, status: response.status, payload: await response.json() as unknown };
  } catch (error) {
    if (error instanceof SyntaxError) return { ok: false, status: 502, error: "invalid_response" };
    throw error;
  }
}

async function readProblem(response: Response): Promise<BackendProblem | undefined> {
  const contentType = response.headers.get("content-type") ?? "";
  if (!contentType.includes("application/problem+json") && !contentType.includes("application/json")) {
    return undefined;
  }
  try {
    const body: unknown = await response.json();
    if (typeof body !== "object" || body === null) return undefined;
    const raw = body as Record<string, unknown>;
    if (typeof raw.code !== "string" && typeof raw.type !== "string") return undefined;
    const problem: BackendProblem = {};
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

export function backendErrorBody(result: Extract<BackendResult, { ok: false }>): Record<string, unknown> {
  return result.problem ? { error: result.error, problem: result.problem } : { error: result.error };
}

export function sameOriginMutation(request: Request): boolean {
  return isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL);
}
