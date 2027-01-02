import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { isUuid } from "@corebank/api-contracts/account-opening";
import { configuredPartyLookupBranchId, jsonNoStore } from "@/lib/party-lookup-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function POST(request: Request) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const branchId = configuredPartyLookupBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const idempotencyKey = request.headers.get("Idempotency-Key")?.trim() ?? "";
  if (!idempotencyKey || idempotencyKey.length > 128) {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }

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
  const body = rawBody as {
    partyType?: unknown;
    displayName?: unknown;
    individualProfile?: {
      firstName?: unknown;
      lastName?: unknown;
      dateOfBirth?: unknown;
      nationalIdHash?: unknown;
    } | null;
  };
  const partyType = body.partyType === "INDIVIDUAL" || body.partyType === "ORGANIZATION"
    ? body.partyType
    : null;
  const displayName = typeof body.displayName === "string" ? body.displayName.trim() : "";
  if (!partyType || !displayName || displayName.length > 200 || !isUuid(branchId)) {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }

  let payload: Record<string, unknown> = {
    partyType,
    displayName,
    managingBranchId: branchId,
  };
  if (partyType === "INDIVIDUAL") {
    const profile = body.individualProfile;
    const firstName = typeof profile?.firstName === "string" ? profile.firstName.trim() : "";
    const lastName = typeof profile?.lastName === "string" ? profile.lastName.trim() : "";
    const dateOfBirth = typeof profile?.dateOfBirth === "string" ? profile.dateOfBirth.trim() : "";
    const nationalIdHash = typeof profile?.nationalIdHash === "string" ? profile.nationalIdHash.trim() : "";
    if (!firstName || !lastName || !/^\d{4}-\d{2}-\d{2}$/.test(dateOfBirth)) {
      return jsonNoStore({ error: "validation_failed" }, 400);
    }
    payload = {
      ...payload,
      individualProfile: {
        firstName,
        lastName,
        dateOfBirth,
        ...(nationalIdHash ? { nationalIdHash } : {}),
      },
    };
  }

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

  const url = new URL(`${base.pathname.replace(/\/+$/, "")}/v1/customers`, base.origin);
  try {
    const response = await fetch(url, {
      method: "POST",
      headers: {
        Accept: "application/json, application/problem+json",
        "Content-Type": "application/json",
        Authorization: `Bearer ${token}`,
        "Idempotency-Key": idempotencyKey,
        "X-Correlation-ID": crypto.randomUUID(),
      },
      body: JSON.stringify(payload),
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
    });
    let resPayload: unknown = null;
    try {
      resPayload = (await response.json()) as unknown;
    } catch {
      resPayload = null;
    }
    if (!response.ok) {
      const error = response.status === 401 ? "unauthorized"
        : response.status === 403 ? "forbidden"
          : response.status === 409 ? "conflict"
            : response.status === 400 ? "validation_failed"
              : "unavailable";
      return jsonNoStore({ error }, response.status);
    }
    return jsonNoStore(resPayload, 201);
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
