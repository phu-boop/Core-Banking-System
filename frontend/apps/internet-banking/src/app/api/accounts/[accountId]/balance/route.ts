import { NextResponse } from "next/server";
import { parsePostedBalance } from "@corebank/api-contracts";
import { backendErrorBody, callBackend, isUuid } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const noStore = { "Cache-Control": "private, no-store" };

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ accountId: string }> },
) {
  const { accountId } = await params;
  if (!isUuid(accountId)) return NextResponse.json({ error: "not_found" }, { status: 404, headers: noStore });
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: noStore });
  const result = await callBackend("ACCOUNT_API_BASE_URL", `/v1/accounts/${accountId}/balance`, token);
  if (!result.ok) return NextResponse.json(backendErrorBody(result), { status: result.status, headers: noStore });
  const balance = parsePostedBalance(result.payload, accountId, "VND");
  if (!balance) return NextResponse.json({ error: "invalid_response" }, { status: 502, headers: noStore });
  return NextResponse.json(balance, { headers: noStore });
}
