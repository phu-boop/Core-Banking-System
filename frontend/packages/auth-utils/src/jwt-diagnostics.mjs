export function getSafeJwtDiagnostics(token, nowMs = Date.now()) {
  if (typeof token !== "string") return null;
  const parts = token.split(".");
  if (parts.length !== 3 || !parts[1]) return null;
  try {
    const payload = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
    if (!payload || typeof payload !== "object" || Array.isArray(payload)) return null;

    const issuer = typeof payload.iss === "string" ? payload.iss : null;
    const audience = Array.isArray(payload.aud)
      ? payload.aud.filter((value) => typeof value === "string")
      : typeof payload.aud === "string"
        ? payload.aud
        : null;
    const azp = typeof payload.azp === "string" ? payload.azp : null;
    const expiresAt = typeof payload.exp === "number" && Number.isFinite(payload.exp)
      ? payload.exp
      : null;
    const isExpired = expiresAt === null ? null : expiresAt * 1000 <= nowMs;

    return {
      issuer,
      audience,
      azp,
      expiresAt,
      isExpired,
    };
  } catch {
    return null;
  }
}

export function logDevJwtDiagnostics(portal, accessToken) {
  if (process.env.NODE_ENV !== "development") return;
  const diagnostics = getSafeJwtDiagnostics(accessToken);
  if (!diagnostics) return;
  console.info(`[${portal}] token diagnostics ${JSON.stringify(diagnostics)}`);
}
