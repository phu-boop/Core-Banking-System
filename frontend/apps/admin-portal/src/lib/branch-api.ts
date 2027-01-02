import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { requestBranchApi } from "@corebank/api-contracts/branch";
import type { BranchApiResult } from "@corebank/api-contracts/branch";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export async function callBranchService(
  pathWithQuery: string,
  accessToken: string,
  options: { method?: "GET" | "POST" | "PATCH"; body?: unknown; correlationId?: string } = {},
): Promise<BranchApiResult> {
  const configured = process.env.BRANCH_SERVICE_BASE_URL;
  if (!configured) return { ok: false, status: 503, error: "configuration_missing" };
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "BRANCH_SERVICE_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, status: 503, error: "configuration_missing" };
    }
    throw error;
  }
  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${pathWithQuery}`, base.origin);
  return requestBranchApi(url.toString(), accessToken, options);
}

export function jsonNoStore(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

export function branchErrorResponse(result: Extract<BranchApiResult, { ok: false }>) {
  return jsonNoStore(
    {
      error: result.error,
      ...(result.problem ? { problem: result.problem } : {}),
    },
    result.status,
  );
}
