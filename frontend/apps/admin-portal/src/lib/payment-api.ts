import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { parsePaymentRecord } from "@corebank/api-contracts/payment-ops";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export function isSameOriginMutation(origin: string | null, authUrl: string | undefined): boolean {
  if (!origin || !authUrl) return false;
  try {
    return new URL(origin).origin === new URL(authUrl).origin;
  } catch (error) {
    if (error instanceof TypeError) return false;
    throw error;
  }
}

export function jsonNoStore(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

export async function proxyPaymentOps(
  path: string,
  accessToken: string,
  options: { method?: "GET" | "POST"; body?: unknown } = {},
) {
  const configured = process.env.PAYMENT_SERVICE_BASE_URL;
  if (!configured) return jsonNoStore({ error: "configuration_missing" }, 503);

  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "PAYMENT_SERVICE_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return jsonNoStore({ error: "configuration_missing" }, 503);
    }
    throw error;
  }

  const headers = new Headers({
    Accept: "application/json, application/problem+json",
    Authorization: `Bearer ${accessToken}`,
    "X-Correlation-Id": crypto.randomUUID(),
  });
  if (options.body !== undefined) headers.set("Content-Type", "application/json");

  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin);
  let response: Response;
  try {
    response = await fetch(url, {
      method: options.method ?? "GET",
      headers,
      ...(options.body === undefined ? {} : { body: JSON.stringify(options.body) }),
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(10_000),
    });
  } catch (error) {
    if (
      error instanceof TypeError ||
      (error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError"))
    ) {
      return jsonNoStore({ error: "unavailable" }, 503);
    }
    throw error;
  }

  let payload: unknown = null;
  let isJson = true;
  try {
    payload = (await response.json()) as unknown;
  } catch (error) {
    if (!(error instanceof SyntaxError)) throw error;
    isJson = false;
  }

  if (!response.ok) {
    const error = response.status === 400 ? "validation_failed"
      : response.status === 401 ? "unauthorized"
        : response.status === 403 ? "forbidden"
          : response.status === 404 ? "not_found"
            : response.status === 409 ? "conflict"
              : response.status === 502 ? "invalid_response"
                : "unavailable";
    const detail = isJson && typeof payload === "object" && payload !== null && "detail" in payload
      && typeof (payload as { detail?: unknown }).detail === "string"
      ? (payload as { detail: string }).detail
      : undefined;
    return jsonNoStore(detail ? { error, detail } : { error }, response.status);
  }
  if (!isJson) return jsonNoStore({ error: "invalid_response" }, 502);
  const parsed = parsePaymentRecord(payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed, 200);
}
