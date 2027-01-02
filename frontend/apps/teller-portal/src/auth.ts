import NextAuth from "next-auth";
import Keycloak from "next-auth/providers/keycloak";
import { verifyChannelAccess } from "@corebank/auth-utils/channel-access";
import { logDevJwtDiagnostics } from "@corebank/auth-utils/jwt-diagnostics";
import { isKeycloakLogoutUrl } from "@corebank/auth-utils/keycloak-logout";
import {
  getJwtExpiresAtMs,
  needsTokenRefresh,
  REFRESH_ACCESS_TOKEN_ERROR,
  refreshKeycloakAccessToken,
} from "@corebank/auth-utils/keycloak-refresh";
import { validateSecureUrl } from "@corebank/auth-utils/secure-url";

const issuer = process.env.AUTH_KEYCLOAK_ISSUER;
const authUrl = process.env.AUTH_URL;
const clientId = process.env.AUTH_KEYCLOAK_ID ?? "core-banking-teller";
const isProduction = process.env.NODE_ENV === "production";

if (issuer) validateSecureUrl(issuer, "AUTH_KEYCLOAK_ISSUER", isProduction);
if (authUrl) validateSecureUrl(authUrl, "AUTH_URL", isProduction);

export const { handlers, auth, signIn, signOut } = NextAuth({
  secret: process.env.AUTH_SECRET,
  useSecureCookies: isProduction,
  cookies: {
    sessionToken: {
      name: "teller.authjs.session-token",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction },
    },
    callbackUrl: {
      name: "teller.authjs.callback-url",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction },
    },
    csrfToken: {
      name: "teller.authjs.csrf-token",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction },
    },
    pkceCodeVerifier: {
      name: "teller.authjs.pkce.code_verifier",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction, maxAge: 900 },
    },
    state: {
      name: "teller.authjs.state",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction, maxAge: 900 },
    },
    nonce: {
      name: "teller.authjs.nonce",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction },
    },
  },
  providers: [
    Keycloak({
      clientId,
      clientSecret: "",
      issuer,
      authorization: { params: { scope: "openid profile email" } },
      checks: ["pkce", "state", "nonce"],
      client: { token_endpoint_auth_method: "none" },
    }),
  ],
  session: { strategy: "jwt", maxAge: 60 * 60 },
  pages: { signIn: "/login" },
  callbacks: {
    async signIn({ account }) {
      const check = await verifyChannelAccess({
        channel: "teller",
        identityBaseUrl: process.env.IDENTITY_SERVICE_BASE_URL ?? process.env.IDENTITY_API_BASE_URL,
        accessToken: account?.access_token,
        isProduction,
      });
      if (!check.allowed) {
        return `/forbidden?reason=${check.reason}`;
      }
      return true;
    },
    async redirect({ url, baseUrl }) {
      const postLogoutRedirectUri = new URL("/login", authUrl ?? baseUrl).toString();
      if (issuer && isKeycloakLogoutUrl(url, { issuer, clientId, postLogoutRedirectUri })) return url;
      try {
        const destination = new URL(url, baseUrl);
        return destination.origin === new URL(baseUrl).origin ? destination.toString() : baseUrl;
      } catch {
        return baseUrl;
      }
    },
    async jwt({ token, account }) {
      if (account) {
        if (!account.access_token) throw new TypeError("Keycloak did not return an access token.");
        token.accessToken = account.access_token;
        token.refreshToken = account.refresh_token;
        token.accessTokenExpiresAt =
          typeof account.expires_at === "number"
            ? account.expires_at * 1000
            : (getJwtExpiresAtMs(account.access_token) ?? undefined);
        token.error = undefined;
        if (account.id_token) token.idToken = account.id_token;
        logDevJwtDiagnostics("teller-portal", token.accessToken);
        return token;
      }

      const expiresAtMs =
        token.accessTokenExpiresAt ?? getJwtExpiresAtMs(token.accessToken);
      if (needsTokenRefresh(expiresAtMs)) {
        const refreshed = await refreshKeycloakAccessToken({
          issuer,
          clientId,
          refreshToken: token.refreshToken,
          isProduction,
        });
        if (refreshed.ok) {
          const check = await verifyChannelAccess({
            channel: "teller",
            identityBaseUrl: process.env.IDENTITY_SERVICE_BASE_URL ?? process.env.IDENTITY_API_BASE_URL,
            accessToken: refreshed.accessToken,
            isProduction,
          });
          if (!check.allowed) {
            token.error = REFRESH_ACCESS_TOKEN_ERROR;
            return token;
          }
          token.accessToken = refreshed.accessToken;
          token.refreshToken = refreshed.refreshToken;
          token.accessTokenExpiresAt = refreshed.expiresAtMs ?? undefined;
          token.error = undefined;
          if (refreshed.idToken) token.idToken = refreshed.idToken;
        } else {
          token.error = REFRESH_ACCESS_TOKEN_ERROR;
        }
      }

      logDevJwtDiagnostics("teller-portal", token.accessToken);
      return token;
    },
    async session({ session, token }) {
      if (token.error) {
        session.error = token.error;
      }
      return session;
    },
  },
});

declare module "next-auth" {
  interface Session {
    error?: typeof REFRESH_ACCESS_TOKEN_ERROR;
  }
}

declare module "next-auth/jwt" {
  interface JWT {
    accessToken?: string;
    refreshToken?: string;
    accessTokenExpiresAt?: number;
    idToken?: string;
    error?: typeof REFRESH_ACCESS_TOKEN_ERROR;
  }
}
