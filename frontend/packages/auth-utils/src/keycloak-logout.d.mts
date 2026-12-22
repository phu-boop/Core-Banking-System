export function isKeycloakLogoutUrl(
  value: string,
  options: { issuer: string; clientId: string; postLogoutRedirectUri: string },
): boolean;
export function createKeycloakLogoutUrl(options: {
  issuer: string;
  clientId: string;
  idToken?: string;
  postLogoutRedirectUri: string;
}): string;
