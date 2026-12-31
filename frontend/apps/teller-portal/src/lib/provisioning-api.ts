import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import {
  isUuid,
  parseProvisioningListResponse,
  parseProvisioningResponse,
  requestProvisioningApi,
  sanitizeProvisioningList,
  sanitizeProvisioningResponse,
} from "@corebank/api-contracts/user-provisioning";
import type { ProvisioningApiResult } from "@corebank/api-contracts/user-provisioning";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export function configuredBranchId(): string | null {
  const branchId = process.env.USER_PROVISIONING_BRANCH_ID?.trim();
  return branchId && isUuid(branchId) ? branchId : null;
}

export async function callIdentityProvisioner(
  path: string,
  accessToken: string,
  options: { method?: "GET" | "POST"; body?: unknown; idempotencyKey?: string } = {},
): Promise<ProvisioningApiResult> {
  const configured = process.env.IDENTITY_PROVISIONER_API_BASE_URL;
  if (!configured) {
    return { ok: false, status: 503, error: "configuration_missing" };
  }
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "IDENTITY_PROVISIONER_API_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, status: 503, error: "configuration_missing" };
    }
    throw error;
  }
  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin);
  return requestProvisioningApi(url.toString(), accessToken, options);
}

export function jsonNoStore(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

export function errorResponse(result: { status: number; error: string; code?: string }) {
  return jsonNoStore(
    { error: result.error, ...(result.code ? { code: result.code } : {}) },
    result.status,
  );
}

export function requestResponse(result: ProvisioningApiResult, status = 200) {
  if (!result.ok) return errorResponse(result);
  const request = parseProvisioningResponse(result.payload);
  if (!request) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore({ request: sanitizeProvisioningResponse(request) }, status);
}

export function listResponse(result: ProvisioningApiResult, branchId: string) {
  if (!result.ok) return errorResponse(result);
  const list = parseProvisioningListResponse(result.payload);
  if (!list) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore({ branchId, ...sanitizeProvisioningList(list) });
}
