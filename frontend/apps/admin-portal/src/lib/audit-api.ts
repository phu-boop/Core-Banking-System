import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { requestAuditApi } from "@corebank/api-contracts/audit";
import type { AuditApiResult } from "@corebank/api-contracts/audit";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export async function callAuditService(
  pathWithQuery: string,
  accessToken: string,
): Promise<AuditApiResult> {
  const configured = process.env.AUDIT_SERVICE_BASE_URL;
  if (!configured) return { ok: false, status: 503, error: "configuration_missing" };
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "AUDIT_SERVICE_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, status: 503, error: "configuration_missing" };
    }
    throw error;
  }
  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${pathWithQuery}`, base.origin);
  return requestAuditApi(url.toString(), accessToken);
}

export function jsonNoStore(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

export function auditErrorResponse(result: Extract<AuditApiResult, { ok: false }>) {
  return jsonNoStore(
    {
      error: result.error,
      ...(result.problem ? { problem: result.problem } : {}),
    },
    result.status,
  );
}
