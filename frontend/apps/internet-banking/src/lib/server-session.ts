import "server-only";
import { getToken } from "next-auth/jwt";
import { headers } from "next/headers";

export async function getServerAccessToken(): Promise<string | null> {
  const secret = process.env.AUTH_SECRET;
  if (!secret) throw new Error("AUTH_SECRET must be configured for server-side sessions.");
  const token = await getToken({
    req: { headers: await headers() },
    secret,
    cookieName: "internet.authjs.session-token",
    secureCookie: process.env.NODE_ENV === "production",
  });
  console.log("getServerAccessToken", { token });
  return typeof token?.accessToken === "string" ? token.accessToken : null;
}
