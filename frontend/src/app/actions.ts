"use server";

import { signOut } from "@/auth";
import { createKeycloakLogoutUrl } from "@/lib/keycloak-logout.mjs";
import { getToken } from "next-auth/jwt";
import { headers } from "next/headers";

export async function signOutAction() {
  const secret = process.env.AUTH_SECRET;
  const issuer = process.env.AUTH_KEYCLOAK_ISSUER;
  const authUrl = process.env.AUTH_URL;
  if (!secret || !issuer || !authUrl) {
    throw new Error("AUTH_SECRET, AUTH_KEYCLOAK_ISSUER, and AUTH_URL must be set to log out.");
  }

  const token = await getToken({
    req: { headers: await headers() },
    secret,
  });
  const postLogoutRedirectUri = new URL("/login", authUrl).toString();
  const logoutUrl = createKeycloakLogoutUrl({
    issuer,
    clientId: process.env.AUTH_KEYCLOAK_ID ?? "core-banking-web",
    idToken: typeof token?.idToken === "string" ? token.idToken : undefined,
    postLogoutRedirectUri,
  });

  await signOut({ redirectTo: logoutUrl });
}
