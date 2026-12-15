const httpResponses = {
  ok: [200, "transfer"],
  unauthorized: [401, "unauthorized"],
  forbidden: [403, "forbidden"],
  "not-found": [404, "not_found"],
  conflict: [409, "conflict"],
  "insufficient-funds": [422, "insufficient_funds"],
  "validation-failed": [400, "validation_failed"],
  "configuration-missing": [503, "configuration_missing"],
  unavailable: [503, "unavailable"],
  "invalid-response": [502, "invalid_response"],
};

export function getSafeJwtDiagnostics(token) {
  const parts = token.split(".");
  if (parts.length !== 3) {
    return null;
  }

  let claims;
  try {
    claims = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
  } catch {
    return null;
  }
  if (typeof claims !== "object" || claims === null || Array.isArray(claims)) {
    return null;
  }

  const issuer =
    typeof claims.iss === "string" ? claims.iss.slice(0, 256) : null;
  const audienceValues = Array.isArray(claims.aud)
    ? claims.aud
    : typeof claims.aud === "string"
      ? [claims.aud]
      : [];
  const audience = audienceValues
    .filter((value) => typeof value === "string")
    .slice(0, 8)
    .map((value) => value.slice(0, 128));
  const expiresAt =
    typeof claims.exp === "number" && Number.isFinite(claims.exp)
      ? claims.exp
      : null;

  return { issuer, audience, expiresAt };
}

export function isAllowedTransferOrigin(origin, authUrl) {
  if (typeof origin !== "string" || typeof authUrl !== "string") {
    return false;
  }
  try {
    return new URL(origin).origin === new URL(authUrl).origin;
  } catch {
    return false;
  }
}

export function transferResultResponse(result) {
  const mapping = httpResponses[result.status];
  if (!mapping) {
    throw new TypeError(`Unsupported transfer API state: ${result.status}`);
  }
  const [status, error] = mapping;
  return result.status === "ok"
    ? { status, body: { transfer: result.transfer } }
    : { status, body: { error } };
}
