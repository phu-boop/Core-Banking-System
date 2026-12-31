import "server-only";
import { getToken } from "next-auth/jwt";
import { headers } from "next/headers";
import {
  getJwtExpiresAtMs,
  needsTokenRefresh,
  refreshKeycloakAccessToken,
} from "@corebank/auth-utils/keycloak-refresh";

export async function getServerAccessToken(): Promise<string | null> {
  const secret = process.env.AUTH_SECRET;
  if (!secret) throw new Error("AUTH_SECRET must be configured for server-side sessions.");
  const token = await getToken({
    req: { headers: await headers() },
    secret,
    cookieName: "teller.authjs.session-token",
    secureCookie: process.env.NODE_ENV === "production",
  });
  if (typeof token?.accessToken !== "string") return null;

  const expiresAtMs =
    typeof token.accessTokenExpiresAt === "number"
      ? token.accessTokenExpiresAt
      : getJwtExpiresAtMs(token.accessToken);
  if (!needsTokenRefresh(expiresAtMs)) {
    return token.accessToken;
  }

  const refreshed = await refreshKeycloakAccessToken({
    issuer: process.env.AUTH_KEYCLOAK_ISSUER,
    clientId: process.env.AUTH_KEYCLOAK_ID ?? "core-banking-teller",
    refreshToken: typeof token.refreshToken === "string" ? token.refreshToken : undefined,
    isProduction: process.env.NODE_ENV === "production",
  });
  return refreshed.ok ? refreshed.accessToken : null;
}

export function isSameOriginMutation(origin: string | null, authUrl: string | undefined): boolean {
  if (!origin || !authUrl) return false;
  try {
    return new URL(origin).origin === new URL(authUrl).origin;
  } catch (error) {
    if (error instanceof TypeError) return false;
    throw error;
  }
}
