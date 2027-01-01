import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { isCashUuid, requestCashApi } from "@corebank/api-contracts/teller-cash";
import type { CashApiResult } from "@corebank/api-contracts/teller-cash";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export function resolveCashBranchId(): string | null {
  const configured = process.env.CASH_BRANCH_ID ?? process.env.USER_PROVISIONING_BRANCH_ID;
  if (!configured || !isCashUuid(configured.trim())) return null;
  return configured.trim();
}

export async function callCashService(
  pathWithQuery: string,
  accessToken: string,
  options: { method?: "GET" | "POST"; body?: unknown; idempotencyKey?: string; correlationId?: string } = {},
): Promise<CashApiResult> {
  const configured = process.env.CASH_SERVICE_BASE_URL;
  if (!configured) return { ok: false, status: 503, error: "configuration_missing" };
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "CASH_SERVICE_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, status: 503, error: "configuration_missing" };
    }
    throw error;
  }
  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${pathWithQuery}`, base.origin);
  return requestCashApi(url.toString(), accessToken, options);
}

export function jsonNoStore(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

export function cashErrorResponse(result: Extract<CashApiResult, { ok: false }>) {
  return jsonNoStore(
    {
      error: result.error,
      ...(result.problem ? { problem: result.problem } : {}),
    },
    result.status,
  );
}
