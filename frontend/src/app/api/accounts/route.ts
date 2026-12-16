import { getToken } from "next-auth/jwt";
import { headers } from "next/headers";
import { NextResponse } from "next/server";
import { loadCustomerAccounts } from "@/lib/account-api";

const noStoreHeaders = { "Cache-Control": "private, no-store" };

function jsonResponse(body: object, status = 200) {
  return NextResponse.json(body, {
    status,
    headers: noStoreHeaders,
  });
}

export async function GET() {
  const secret = process.env.AUTH_SECRET;
  if (!secret) {
    throw new Error("AUTH_SECRET must be set in the frontend environment.");
  }

  const token = await getToken({
    req: { headers: await headers() },
    secret,
  });
  if (typeof token?.accessToken !== "string") {
    return jsonResponse({ error: "unauthorized" }, 401);
  }

  const result = await loadCustomerAccounts(token.accessToken);
  switch (result.status) {
    case "authenticated":
      return jsonResponse({ accounts: result.accounts });
    case "unauthorized":
      return jsonResponse({ error: "unauthorized" }, 401);
    case "forbidden":
      return jsonResponse({ error: "forbidden" }, 403);
    case "configuration-missing":
      return jsonResponse({ error: "configuration_missing" }, 503);
    case "unavailable":
      return jsonResponse({ error: "unavailable" }, 503);
    case "invalid-response":
      return jsonResponse({ error: "invalid_response" }, 502);
    default: {
      const exhaustiveCheck: never = result;
      throw new Error(`Unsupported Account API state: ${exhaustiveCheck}`);
    }
  }
}
