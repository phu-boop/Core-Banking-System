export function createKeycloakLogoutUrl({
  issuer,
  clientId,
  idToken,
  postLogoutRedirectUri,
}) {
  const issuerUrl = new URL(issuer);
  const realmPath = issuerUrl.pathname.replace(/\/+$/, "");
  const logoutUrl = new URL(
    `${realmPath}/protocol/openid-connect/logout`,
    issuerUrl.origin,
  );
  logoutUrl.searchParams.set("client_id", clientId);
  logoutUrl.searchParams.set("post_logout_redirect_uri", postLogoutRedirectUri);
  if (idToken) {
    logoutUrl.searchParams.set("id_token_hint", idToken);
  }
  return logoutUrl.toString();
}

export function isKeycloakLogoutUrl(
  url,
  { issuer, clientId, postLogoutRedirectUri },
) {
  try {
    const issuerUrl = new URL(issuer);
    const realmPath = issuerUrl.pathname.replace(/\/+$/, "");
    const candidate = new URL(url, issuerUrl.origin);
    return candidate.origin === issuerUrl.origin
      && candidate.pathname === `${realmPath}/protocol/openid-connect/logout`
      && candidate.searchParams.get("client_id") === clientId
      && candidate.searchParams.get("post_logout_redirect_uri") === postLogoutRedirectUri;
  } catch {
    return false;
  }
}
