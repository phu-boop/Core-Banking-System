import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";

const NO_STORE = { "Cache-Control": "private, no-store" };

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
  return NextResponse.json(body, { status, headers: NO_STORE });
}

export async function proxyLedgerOps(
  path: string,
  accessToken: string,
  options: { method?: "GET" | "POST"; body?: unknown; actor?: string } = {},
) {
  const configured = process.env.LEDGER_SERVICE_BASE_URL;
  if (!configured) return jsonNoStore({ error: "configuration_missing" }, 503);
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "LEDGER_SERVICE_BASE_URL",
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
  if (options.actor) headers.set("X-Actor", options.actor);
  if (options.body !== undefined) headers.set("Content-Type", "application/json");

  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin);
  try {
    const response = await fetch(url, {
      method: options.method ?? "GET",
      headers,
      ...(options.body === undefined ? {} : { body: JSON.stringify(options.body) }),
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
    });
    let payload: unknown = null;
    try {
      payload = (await response.json()) as unknown;
    } catch {
      payload = null;
    }
    if (!response.ok) {
      const error = response.status === 400 ? "validation_failed"
        : response.status === 401 ? "unauthorized"
          : response.status === 403 ? "forbidden"
            : response.status === 404 ? "not_found"
              : response.status === 409 ? "conflict"
                : "unavailable";
      return jsonNoStore({ error }, response.status);
    }
    return jsonNoStore(payload, 200);
  } catch (error) {
    if (
      error instanceof TypeError ||
      (error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError"))
    ) {
      return jsonNoStore({ error: "unavailable" }, 503);
    }
    throw error;
  }
}
