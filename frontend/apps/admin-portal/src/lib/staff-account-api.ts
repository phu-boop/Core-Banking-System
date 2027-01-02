import "server-only";
import { NextResponse } from "next/server";
import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { parseStaffAccountList } from "@corebank/api-contracts/staff-account";
import { isUuid } from "@corebank/api-contracts/account-opening";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

export function configuredStaffAccountBranchId(): string | null {
  const raw = (
    process.env.ACCOUNT_OPENING_BRANCH_ID ??
    process.env.USER_PROVISIONING_BRANCH_ID
  )?.trim();
  return raw && isUuid(raw) ? raw : null;
}

export function jsonNoStore(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

export async function proxyStaffAccountLookup(path: string, accessToken: string) {
  const configured = process.env.ACCOUNT_API_BASE_URL;
  if (!configured) return jsonNoStore({ error: "configuration_missing" }, 503);

  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "ACCOUNT_API_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return jsonNoStore({ error: "configuration_missing" }, 503);
    }
    throw error;
  }

  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin);
  let response: Response;
  try {
    response = await fetch(url, {
      method: "GET",
      headers: {
        Accept: "application/json, application/problem+json",
        Authorization: `Bearer ${accessToken}`,
        "X-Correlation-ID": crypto.randomUUID(),
      },
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
    });
  } catch (error) {
    if (
      error instanceof TypeError ||
      (error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError"))
    ) {
      return jsonNoStore({ error: "unavailable" }, 503);
    }
    throw error;
  }

  let payload: unknown = null;
  let isJson = true;
  try {
    payload = (await response.json()) as unknown;
  } catch (error) {
    if (!(error instanceof SyntaxError)) throw error;
    isJson = false;
  }

  if (!response.ok) {
    const error = response.status === 401 ? "unauthorized"
      : response.status === 403 ? "forbidden"
        : response.status === 400 ? "validation_failed"
          : response.status === 502 ? "invalid_response"
            : "unavailable";
    return jsonNoStore({ error }, response.status);
  }
  if (!isJson) return jsonNoStore({ error: "invalid_response" }, 502);
  const parsed = parseStaffAccountList(payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed, 200);
}
