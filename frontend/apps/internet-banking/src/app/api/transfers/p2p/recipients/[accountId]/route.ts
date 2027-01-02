import { NextResponse } from "next/server";
import { backendErrorBody, callBackend, isUuid } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function GET(
  _request: Request,
  context: { params: Promise<{ accountId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });
  const { accountId } = await context.params;
  if (!isUuid(accountId)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  const result = await callBackend(
    "TRANSFER_API_BASE_URL",
    `/v1/transfers/p2p/recipients/${accountId}`,
    token,
  );
  if (!result.ok) {
    return NextResponse.json(backendErrorBody(result), { status: result.status, headers: NO_STORE });
  }
  return NextResponse.json(result.payload, { status: 200, headers: NO_STORE });
}
