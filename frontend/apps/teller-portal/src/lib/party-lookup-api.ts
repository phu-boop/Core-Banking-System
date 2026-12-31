import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import {
  parsePartyLookupResponse,
  requestPartyLookupApi,
} from "@corebank/api-contracts/party-lookup";
import type { PartyLookupResult } from "@corebank/api-contracts/party-lookup";
import { isUuid } from "@corebank/api-contracts/account-opening";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export function configuredPartyLookupBranchId(): string | null {
  const raw = (
    process.env.ACCOUNT_OPENING_BRANCH_ID ??
    process.env.USER_PROVISIONING_BRANCH_ID
  )?.trim();
  return raw && isUuid(raw) ? raw : null;
}

export async function callPartyLookupService(
  path: string,
  accessToken: string,
): Promise<PartyLookupResult> {
  const configured = process.env.PARTY_SERVICE_BASE_URL;
  if (!configured) {
    return { ok: false, status: 503, error: "configuration_missing" };
  }
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "PARTY_SERVICE_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, status: 503, error: "configuration_missing" };
    }
    throw error;
  }
  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin);
  return requestPartyLookupApi(url.toString(), accessToken);
}

export function jsonNoStore(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

export function partyLookupResponse(result: PartyLookupResult) {
  if (!result.ok) {
    return jsonNoStore(
      {
        error: result.error,
        ...(result.problem ? { problem: result.problem } : {}),
      },
      result.status,
    );
  }
  const parsed = parsePartyLookupResponse(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
