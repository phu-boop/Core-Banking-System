import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import {
  isUuid,
  parseLifecycleListResponse,
  parseLifecycleResponse,
  requestLifecycleApi,
} from "@corebank/api-contracts/account-lifecycle";
import type { LifecycleApiResult } from "@corebank/api-contracts/account-lifecycle";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export function configuredLifecycleBranchId(): string | null {
  const raw = (
    process.env.ACCOUNT_OPENING_BRANCH_ID ??
    process.env.USER_PROVISIONING_BRANCH_ID
  )?.trim();
  return raw && isUuid(raw) ? raw : null;
}

export async function callLifecycleService(
  path: string,
  accessToken: string,
  options: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
    correlationId?: string;
  } = {},
): Promise<LifecycleApiResult> {
  const configured = process.env.ACCOUNT_API_BASE_URL;
  if (!configured) return { ok: false, status: 503, error: "configuration_missing" };
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "ACCOUNT_API_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, status: 503, error: "configuration_missing" };
    }
    throw error;
  }
  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin);
  return requestLifecycleApi(url.toString(), accessToken, options);
}

export function jsonNoStore(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

export function lifecycleErrorResponse(result: Extract<LifecycleApiResult, { ok: false }>) {
  return jsonNoStore(
    {
      error: result.error,
      ...(result.problem ? { problem: result.problem } : {}),
    },
    result.status,
  );
}

export function lifecycleRequestResponse(result: LifecycleApiResult, status = 200) {
  if (!result.ok) return lifecycleErrorResponse(result);
  const parsed = parseLifecycleResponse(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore({ request: parsed }, status);
}

export function lifecycleListResponse(result: LifecycleApiResult, branchId: string) {
  if (!result.ok) return lifecycleErrorResponse(result);
  const parsed = parseLifecycleListResponse(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore({ branchId, ...parsed });
}
