"use server";

import { signOut } from "@/auth";
import { createKeycloakLogoutUrl } from "@corebank/auth-utils/keycloak-logout";
import { getToken } from "next-auth/jwt";
import { headers } from "next/headers";

export async function signOutAction() {
  const secret = process.env.AUTH_SECRET;
  const issuer = process.env.AUTH_KEYCLOAK_ISSUER;
  const authUrl = process.env.AUTH_URL;
  if (!secret || !issuer || !authUrl) {
    throw new Error("Auth.js, Keycloak issuer, and app URL configuration are required to log out.");
  }
  const token = await getToken({
    req: { headers: await headers() },
    secret,
    cookieName: "teller.authjs.session-token",
    secureCookie: process.env.NODE_ENV === "production",
  });
  const destination = createKeycloakLogoutUrl({
    issuer,
    clientId: process.env.AUTH_KEYCLOAK_ID ?? "core-banking-teller",
    idToken: typeof token?.idToken === "string" ? token.idToken : undefined,
    postLogoutRedirectUri: new URL("/login", authUrl).toString(),
  });
  await signOut({ redirectTo: destination });
}
