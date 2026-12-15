import { NextResponse } from "next/server";
import { getRetailTransfer } from "@/lib/transfer-api";
import {
  getTransferAccessToken,
  transferJsonResponse,
} from "@/lib/transfer-route";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ transferId: string }> },
) {
  const accessToken = await getTransferAccessToken();
  if (!accessToken) {
    return transferJsonResponse({ status: "unauthorized" });
  }

  const { transferId } = await params;
  if (!/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(transferId)) {
    return NextResponse.json(
      { error: "validation_failed" },
      { status: 400, headers: { "Cache-Control": "private, no-store" } },
    );
  }
  return transferJsonResponse(await getRetailTransfer(transferId, accessToken));
}
