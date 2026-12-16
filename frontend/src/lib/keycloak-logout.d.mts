export function createKeycloakLogoutUrl(options: {
  issuer: string;
  clientId: string;
  idToken?: string;
  postLogoutRedirectUri: string;
}): string;

export function isKeycloakLogoutUrl(
  url: string,
  options: {
    issuer: string;
    clientId: string;
    postLogoutRedirectUri: string;
  },
): boolean;
