export function isKeycloakLogoutUrl(value, { issuer, clientId, postLogoutRedirectUri }) {
  try {
    const url = new URL(value);
    const expected = new URL(`${issuer.replace(/\/+$/, "")}/protocol/openid-connect/logout`);
    return url.origin === expected.origin &&
      url.pathname === expected.pathname &&
      url.searchParams.get("client_id") === clientId &&
      url.searchParams.get("post_logout_redirect_uri") === postLogoutRedirectUri;
  } catch {
    return false;
  }
}

export function createKeycloakLogoutUrl({ issuer, clientId, idToken, postLogoutRedirectUri }) {
  const url = new URL(`${issuer.replace(/\/+$/, "")}/protocol/openid-connect/logout`);
  url.searchParams.set("client_id", clientId);
  url.searchParams.set("post_logout_redirect_uri", postLogoutRedirectUri);
  if (idToken) url.searchParams.set("id_token_hint", idToken);
  return url.toString();
}
