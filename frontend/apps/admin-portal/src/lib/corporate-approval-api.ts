import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { requestCorporateApi } from "@corebank/api-contracts/corporate-approval";
import type { CorporateApiResult } from "@corebank/api-contracts/corporate-approval";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export async function callCorporateService(
  path: string,
  accessToken: string,
  options: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
    correlationId?: string;
  } = {},
): Promise<CorporateApiResult> {
  const configured = process.env.CORPORATE_SERVICE_BASE_URL;
  if (!configured) return { ok: false, status: 503, error: "configuration_missing" };
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "CORPORATE_SERVICE_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, status: 503, error: "configuration_missing" };
    }
    throw error;
  }
  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin);
  return requestCorporateApi(url.toString(), accessToken, options);
}

export function jsonNoStore(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

export function corporateErrorResponse(result: Extract<CorporateApiResult, { ok: false }>) {
  return jsonNoStore(
    {
      error: result.error,
      ...(result.problem ? { problem: result.problem } : {}),
    },
    result.status,
  );
}
