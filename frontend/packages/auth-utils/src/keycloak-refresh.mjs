import { InvalidSecureUrlError, validateSecureUrl } from "./secure-url.mjs";

export const KEYCLOAK_REFRESH_BUFFER_MS = 60_000;
export const REFRESH_ACCESS_TOKEN_ERROR = "RefreshAccessTokenError";

export function getJwtExpiresAtMs(token) {
  if (typeof token !== "string") return null;
  const parts = token.split(".");
  if (parts.length !== 3 || !parts[1]) return null;
  try {
    const payload = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
    if (!payload || typeof payload !== "object" || Array.isArray(payload)) return null;
    if (typeof payload.exp !== "number" || !Number.isFinite(payload.exp)) return null;
    return payload.exp * 1000;
  } catch {
    return null;
  }
}

export function needsTokenRefresh(
  expiresAtMs,
  nowMs = Date.now(),
  bufferMs = KEYCLOAK_REFRESH_BUFFER_MS,
) {
  if (typeof expiresAtMs !== "number" || !Number.isFinite(expiresAtMs)) return false;
  return nowMs >= expiresAtMs - bufferMs;
}

export async function refreshKeycloakAccessToken({
  issuer,
  clientId,
  refreshToken,
  isProduction = process.env.NODE_ENV === "production",
  fetchImpl = fetch,
  nowMs = Date.now(),
  timeoutMs = 8_000,
}) {
  if (typeof issuer !== "string" || !issuer.trim()) {
    return { ok: false, error: "refresh_configuration_missing" };
  }
  if (typeof clientId !== "string" || !clientId.trim()) {
    return { ok: false, error: "refresh_configuration_missing" };
  }
  if (typeof refreshToken !== "string" || !refreshToken) {
    return { ok: false, error: "refresh_token_missing" };
  }

  let base;
  try {
    base = validateSecureUrl(issuer, "AUTH_KEYCLOAK_ISSUER", isProduction);
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { ok: false, error: "refresh_configuration_missing" };
    }
    throw error;
  }

  const tokenUrl = new URL(
    `${base.pathname.replace(/\/+$/, "")}/protocol/openid-connect/token`,
    base.origin,
  );
  const body = new URLSearchParams({
    grant_type: "refresh_token",
    client_id: clientId,
    refresh_token: refreshToken,
  });

  let response;
  try {
    response = await fetchImpl(tokenUrl.toString(), {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded", Accept: "application/json" },
      body: body.toString(),
      cache: "no-store",
      signal: AbortSignal.timeout(timeoutMs),
    });
  } catch (error) {
    if (
      error instanceof Error &&
      (error.name === "TimeoutError" || error.name === "AbortError" || error instanceof TypeError)
    ) {
      return { ok: false, error: "refresh_unavailable" };
    }
    throw error;
  }

  if (!response.ok) {
    return { ok: false, error: "refresh_failed", status: response.status };
  }

  let payload;
  try {
    payload = await response.json();
  } catch (error) {
    if (error instanceof SyntaxError) {
      return { ok: false, error: "refresh_invalid_response" };
    }
    throw error;
  }

  if (
    !payload ||
    typeof payload !== "object" ||
    typeof payload.access_token !== "string" ||
    !payload.access_token
  ) {
    return { ok: false, error: "refresh_invalid_response" };
  }

  const expiresAtMs =
    typeof payload.expires_in === "number" &&
    Number.isFinite(payload.expires_in) &&
    payload.expires_in > 0
      ? nowMs + payload.expires_in * 1000
      : getJwtExpiresAtMs(payload.access_token);

  return {
    ok: true,
    accessToken: payload.access_token,
    refreshToken:
      typeof payload.refresh_token === "string" && payload.refresh_token
        ? payload.refresh_token
        : refreshToken,
    idToken:
      typeof payload.id_token === "string" && payload.id_token ? payload.id_token : undefined,
    expiresAtMs,
  };
}
