import "server-only";
import { getToken } from "next-auth/jwt";
import { headers } from "next/headers";

export async function getServerAccessToken(): Promise<string | null> {
  const secret = process.env.AUTH_SECRET;
  if (!secret) throw new Error("AUTH_SECRET must be configured for server-side sessions.");
  const token = await getToken({
    req: { headers: await headers() },
    secret,
    cookieName: "teller.authjs.session-token",
    secureCookie: process.env.NODE_ENV === "production",
  });
  return typeof token?.accessToken === "string" ? token.accessToken : null;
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
