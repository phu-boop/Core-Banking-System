import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { isUuid } from "@corebank/api-contracts/account-opening";
import { jsonNoStore } from "@/lib/party-lookup-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

async function callParty(path: string, token: string, options: { method?: "GET" | "PATCH"; body?: unknown } = {}) {
  const configured = process.env.PARTY_SERVICE_BASE_URL;
  if (!configured) return jsonNoStore({ error: "configuration_missing" }, 503);
  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "PARTY_SERVICE_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return jsonNoStore({ error: "configuration_missing" }, 503);
    }
    throw error;
  }
  const url = new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin);
  const headers = new Headers({
    Accept: "application/json, application/problem+json",
    Authorization: `Bearer ${token}`,
    "X-Correlation-ID": crypto.randomUUID(),
  });
  if (options.body !== undefined) headers.set("Content-Type", "application/json");
  try {
    const response = await fetch(url, {
      method: options.method ?? "GET",
      headers,
      ...(options.body === undefined ? {} : { body: JSON.stringify(options.body) }),
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
    });
    let payload: unknown = null;
    try {
      payload = (await response.json()) as unknown;
    } catch {
      payload = null;
    }
    if (!response.ok) {
      const error = response.status === 401 ? "unauthorized"
        : response.status === 403 ? "forbidden"
          : response.status === 404 ? "not_found"
            : response.status === 409 ? "conflict"
              : response.status === 400 ? "validation_failed"
                : "unavailable";
      return jsonNoStore({ error }, response.status);
    }
    return jsonNoStore(payload, response.status);
  } catch (error) {
    if (
      error instanceof TypeError ||
      (error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError"))
    ) {
      return jsonNoStore({ error: "unavailable" }, 503);
    }
    throw error;
  }
}

export async function GET(
  _request: Request,
  context: { params: Promise<{ partyId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { partyId } = await context.params;
  if (!isUuid(partyId)) return jsonNoStore({ error: "validation_failed" }, 400);
  return callParty(`/v1/customers/${partyId}`, token, { method: "GET" });
}

export async function PATCH(
  request: Request,
  context: { params: Promise<{ partyId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { partyId } = await context.params;
  if (!isUuid(partyId)) return jsonNoStore({ error: "validation_failed" }, 400);

  let rawBody: unknown;
  try {
    rawBody = (await request.json()) as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) return jsonNoStore({ error: "validation_failed" }, 400);
    throw error;
  }
  if (typeof rawBody !== "object" || rawBody === null || Array.isArray(rawBody)) {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }
  const body = rawBody as { displayName?: unknown; managingBranchId?: unknown; version?: unknown };
  const displayName = typeof body.displayName === "string" ? body.displayName.trim() : "";
  const managingBranchId = typeof body.managingBranchId === "string" ? body.managingBranchId.trim() : "";
  const version = typeof body.version === "number" ? body.version : Number.NaN;
  if (!displayName || displayName.length > 200 || !isUuid(managingBranchId) || !Number.isSafeInteger(version) || version < 0) {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }

  return callParty(`/v1/customers/${partyId}`, token, {
    method: "PATCH",
    body: { displayName, managingBranchId, version },
  });
}
