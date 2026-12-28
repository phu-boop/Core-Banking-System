import { NextResponse } from "next/server";
import { parseRetailTransfer } from "@corebank/api-contracts";
import { backendErrorBody, callBackend, isUuid, sameOriginMutation } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const noStore = { "Cache-Control": "private, no-store" };

export async function POST(
  request: Request,
  { params }: { params: Promise<{ transferId: string }> },
) {
  if (!sameOriginMutation(request)) return NextResponse.json({ error: "forbidden" }, { status: 403, headers: noStore });
  const { transferId } = await params;
  if (!isUuid(transferId)) return NextResponse.json({ error: "not_found" }, { status: 404, headers: noStore });
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: noStore });
  const result = await callBackend("TRANSFER_API_BASE_URL", `/v1/transfers/internal/${transferId}/reconcile`, token, { method: "POST" });
  if (!result.ok) return NextResponse.json(backendErrorBody(result), { status: result.status, headers: noStore });
  const transfer = parseRetailTransfer(result.payload);
  if (!transfer) return NextResponse.json({ error: "invalid_response" }, { status: 502, headers: noStore });
  return NextResponse.json({ transfer }, { headers: noStore });
}
