import { NextResponse } from "next/server";
import { parseAccounts } from "@corebank/api-contracts";
import { backendErrorBody, callBackend } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const noStore = { "Cache-Control": "private, no-store" };

export async function GET() {
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: noStore });
  const result = await callBackend("ACCOUNT_API_BASE_URL", "/v1/accounts", token);
  if (!result.ok) return NextResponse.json(backendErrorBody(result), { status: result.status, headers: noStore });
  const accounts = parseAccounts(result.payload);
  if (!accounts) return NextResponse.json({ error: "invalid_response" }, { status: 502, headers: noStore });
  return NextResponse.json({ accounts }, { headers: noStore });
}
