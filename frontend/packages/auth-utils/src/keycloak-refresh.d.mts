export const KEYCLOAK_REFRESH_BUFFER_MS: number;
export const REFRESH_ACCESS_TOKEN_ERROR: "RefreshAccessTokenError";

export type RefreshAccessTokenResult =
  | {
      ok: true;
      accessToken: string;
      refreshToken: string;
      idToken?: string;
      expiresAtMs: number | null;
    }
  | {
      ok: false;
      error:
        | "refresh_configuration_missing"
        | "refresh_token_missing"
        | "refresh_unavailable"
        | "refresh_failed"
        | "refresh_invalid_response";
      status?: number;
    };

export function getJwtExpiresAtMs(token: string | undefined | null): number | null;
export function needsTokenRefresh(
  expiresAtMs: number | undefined | null,
  nowMs?: number,
  bufferMs?: number,
): boolean;
export function refreshKeycloakAccessToken(params: {
  issuer: string | undefined;
  clientId: string;
  refreshToken: string | undefined;
  isProduction?: boolean;
  fetchImpl?: typeof fetch;
  nowMs?: number;
  timeoutMs?: number;
}): Promise<RefreshAccessTokenResult>;
