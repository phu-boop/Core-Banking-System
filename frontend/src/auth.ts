import NextAuth from "next-auth";
import Keycloak from "next-auth/providers/keycloak";
import { isKeycloakLogoutUrl } from "@/lib/keycloak-logout.mjs";
import { validateSecureUrl } from "@/lib/secure-url.mjs";

const issuer = process.env.AUTH_KEYCLOAK_ISSUER;
const secret = process.env.AUTH_SECRET;
const isProduction = process.env.NODE_ENV === "production";

if (issuer) {
  validateSecureUrl(issuer, "AUTH_KEYCLOAK_ISSUER", isProduction);
}
if (process.env.AUTH_URL) {
  validateSecureUrl(process.env.AUTH_URL, "AUTH_URL", isProduction);
}

export const { handlers, auth, signIn, signOut } = NextAuth({
  secret,
  useSecureCookies: process.env.NODE_ENV === "production",
  providers: [
    Keycloak({
      clientId: process.env.AUTH_KEYCLOAK_ID ?? "core-banking-web",
      clientSecret: "",
      issuer,
      authorization: {
        params: {
          scope: "openid profile email",
        },
      },
      checks: ["pkce", "state", "nonce"],
      client: {
        token_endpoint_auth_method: "none",
      },
    }),
  ],
  session: {
    strategy: "jwt",
    maxAge: 60 * 60,
  },
  pages: {
    signIn: "/login",
  },
  callbacks: {
    async redirect({ url, baseUrl }) {
      const clientId = process.env.AUTH_KEYCLOAK_ID ?? "core-banking-web";
      const postLogoutRedirectUri = new URL(
        "/login",
        process.env.AUTH_URL ?? baseUrl,
      ).toString();
      if (issuer && isKeycloakLogoutUrl(url, {
        issuer,
        clientId,
        postLogoutRedirectUri,
      })) {
        return url;
      }

      try {
        const destination = new URL(url, baseUrl);
        return destination.origin === new URL(baseUrl).origin
          ? destination.toString()
          : baseUrl;
      } catch {
        return baseUrl;
      }
    },
    async jwt({ token, account }) {
      console.log(token);
      if (account) {
        if (!account.access_token) {
          throw new TypeError("Keycloak did not return an access token.");
        }
        token.accessToken = account.access_token;
        if (account.id_token) {
          token.idToken = account.id_token;
        }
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
