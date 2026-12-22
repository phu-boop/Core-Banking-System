import "server-only";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { isSameOriginMutation, isUuid, isValidTransferInput } from "@/lib/request-validation.mjs";

export type BackendResult =
  | { ok: true; status: number; payload: unknown }
  | { ok: false; status: number; error: string };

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
  const headers = new Headers({ Accept: "application/json", Authorization: `Bearer ${accessToken}` });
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
    const status = [400, 401, 403, 404, 409, 422].includes(response.status)
      ? response.status
      : response.status === 502
        ? 502
        : 503;
    const error = status === 401 ? "unauthorized"
      : status === 403 ? "forbidden"
        : status === 404 ? "not_found"
          : status === 409 ? "conflict"
            : status === 422 ? "business_rejected"
              : status === 400 ? "validation_failed"
                : "unavailable";
    return { ok: false, status, error };
  }

  try {
    return { ok: true, status: response.status, payload: await response.json() as unknown };
  } catch (error) {
    if (error instanceof SyntaxError) return { ok: false, status: 502, error: "invalid_response" };
    throw error;
  }
}

export function sameOriginMutation(request: Request): boolean {
  return isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL);
}
