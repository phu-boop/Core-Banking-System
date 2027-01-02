import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export function jsonNoStore(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

export async function proxyTransferPolicy(
  path: string,
  accessToken: string,
  options: { method?: "GET" | "PUT"; body?: unknown } = {},
) {
  const configured = process.env.TRANSFER_API_BASE_URL;
  if (!configured) return jsonNoStore({ error: "configuration_missing" }, 503);
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "TRANSFER_API_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return jsonNoStore({ error: "configuration_missing" }, 503);
    }
    throw error;
  }
  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin);
  try {
    const response = await fetch(url, {
      method: options.method ?? "GET",
      headers: {
        Accept: "application/json, application/problem+json",
        Authorization: `Bearer ${accessToken}`,
        "X-Correlation-Id": crypto.randomUUID(),
        ...(options.body === undefined ? {} : { "Content-Type": "application/json" }),
      },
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
      const error = response.status === 401 ? "unauthorized"
        : response.status === 403 ? "forbidden"
          : response.status === 400 ? "validation_failed"
            : "unavailable";
      return jsonNoStore(
        {
          error,
          ...(payload && typeof payload === "object" && "detail" in payload ? { detail: payload.detail } : {}),
        },
        response.status,
      );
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
