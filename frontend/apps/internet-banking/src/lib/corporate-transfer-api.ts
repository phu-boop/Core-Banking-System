import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { requestCorporateTransferApi } from "@corebank/api-contracts/corporate-transfer";
import type { CorporateTransferApiResult } from "@corebank/api-contracts/corporate-transfer";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export async function callTransferService(
  path: string,
  accessToken: string,
  options: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
    correlationId?: string;
  } = {},
): Promise<CorporateTransferApiResult> {
  const configured = process.env.TRANSFER_API_BASE_URL;
  if (!configured) return { ok: false, status: 503, error: "configuration_missing" };
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "TRANSFER_API_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, status: 503, error: "configuration_missing" };
    }
    throw error;
  }
  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin);
  return requestCorporateTransferApi(url.toString(), accessToken, options);
}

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

export function corporateTransferErrorResponse(
  result: Extract<CorporateTransferApiResult, { ok: false }>,
) {
  return jsonNoStore(
    {
      error: result.error,
      ...(result.problem ? { problem: result.problem } : {}),
    },
    result.status,
  );
}
