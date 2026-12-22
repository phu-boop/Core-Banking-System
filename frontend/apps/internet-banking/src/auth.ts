import NextAuth from "next-auth";
import Keycloak from "next-auth/providers/keycloak";
import { isKeycloakLogoutUrl } from "@corebank/auth-utils/keycloak-logout";
import { validateSecureUrl } from "@corebank/auth-utils/secure-url";

const issuer = process.env.AUTH_KEYCLOAK_ISSUER;
const authUrl = process.env.AUTH_URL;
const isProduction = process.env.NODE_ENV === "production";

if (issuer) validateSecureUrl(issuer, "AUTH_KEYCLOAK_ISSUER", isProduction);
if (authUrl) validateSecureUrl(authUrl, "AUTH_URL", isProduction);

export const { handlers, auth, signIn, signOut } = NextAuth({
  secret: process.env.AUTH_SECRET,
  useSecureCookies: isProduction,
  cookies: {
    sessionToken: {
      name: "internet.authjs.session-token",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction },
    },
    callbackUrl: {
      name: "internet.authjs.callback-url",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction },
    },
    csrfToken: {
      name: "internet.authjs.csrf-token",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction },
    },
    pkceCodeVerifier: {
      name: "internet.authjs.pkce.code_verifier",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction, maxAge: 900 },
    },
    state: {
      name: "internet.authjs.state",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction, maxAge: 900 },
    },
    nonce: {
      name: "internet.authjs.nonce",
      options: { httpOnly: true, sameSite: "lax", path: "/", secure: isProduction },
    },
  },
  providers: [
    Keycloak({
      clientId: process.env.AUTH_KEYCLOAK_ID ?? "core-banking-web",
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
    async redirect({ url, baseUrl }) {
      const clientId = process.env.AUTH_KEYCLOAK_ID ?? "core-banking-web";
      const postLogoutRedirectUri = new URL("/login", authUrl ?? baseUrl).toString();
      if (issuer && isKeycloakLogoutUrl(url, { issuer, clientId, postLogoutRedirectUri })) {
        return url;
      }
      try {
        const destination = new URL(url, baseUrl);
        return destination.origin === new URL(baseUrl).origin ? destination.toString() : baseUrl;
      } catch {
        return baseUrl;
      }
    },
    async jwt({ token, account }) {
      console.log("JWT callback called with token:", token, "and account:", account);
      if (account) {
        if (!account.access_token) throw new TypeError("Keycloak did not return an access token.");
        token.accessToken = account.access_token;
        if (account.id_token) token.idToken = account.id_token;
      }
      return token;
    },
  },
});

declare module "next-auth/jwt" {
  interface JWT {
    accessToken?: string;
    idToken?: string;
  }
}
