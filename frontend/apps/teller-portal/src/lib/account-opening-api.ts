import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import {
  isUuid,
  parseAccountOpeningListResponse,
  parseAccountOpeningResponse,
  requestAccountOpeningApi,
} from "@corebank/api-contracts/account-opening";
import type { AccountOpeningApiResult } from "@corebank/api-contracts/account-opening";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export function configuredAccountOpeningBranchId(): string | null {
  const raw = (
    process.env.ACCOUNT_OPENING_BRANCH_ID ??
    process.env.USER_PROVISIONING_BRANCH_ID
  )?.trim();
  return raw && isUuid(raw) ? raw : null;
}

export async function callAccountOpeningService(
  path: string,
  accessToken: string,
  options: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
    correlationId?: string;
  } = {},
): Promise<AccountOpeningApiResult> {
  const configured = process.env.ACCOUNT_API_BASE_URL;
  if (!configured) {
    return { ok: false, status: 503, error: "configuration_missing" };
  }
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "ACCOUNT_API_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    console.log("error" ,error);
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, status: 503, error: "configuration_missing" };
    }
    throw error;
  }
  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin);
  return requestAccountOpeningApi(url.toString(), accessToken, options);
}

export function jsonNoStore(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

export function accountOpeningErrorResponse(
  result: Extract<AccountOpeningApiResult, { ok: false }>,
) {
  return jsonNoStore(
    {
      error: result.error,
      ...(result.problem ? { problem: result.problem } : {}),
    },
    result.status,
  );
}

export function accountOpeningRequestResponse(result: AccountOpeningApiResult, status = 200) {
  if (!result.ok) return accountOpeningErrorResponse(result);
  const parsed = parseAccountOpeningResponse(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore({ request: parsed }, status);
}

export function accountOpeningListResponse(result: AccountOpeningApiResult, branchId: string) {
  if (!result.ok) return accountOpeningErrorResponse(result);
  const parsed = parseAccountOpeningListResponse(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore({ branchId, ...parsed });
}
