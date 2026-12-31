import { NextResponse } from "next/server";
import { accountsInteraction } from "@/lib/bff-interactions.mjs";
import { callBackend } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET() {
  const result = await accountsInteraction({ getToken: getServerAccessToken, backend: callBackend });
  return NextResponse.json(result.body, { status: result.status, headers: result.headers });
}
