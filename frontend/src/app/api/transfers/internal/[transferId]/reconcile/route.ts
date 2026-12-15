import { NextResponse } from "next/server";
import { reconcileRetailTransfer } from "@/lib/transfer-api";
import {
  getTransferAccessToken,
  isSameOriginTransferRequest,
  transferJsonResponse,
} from "@/lib/transfer-route";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ transferId: string }> },
) {
  if (!isSameOriginTransferRequest(request)) {
    return NextResponse.json(
      { error: "forbidden" },
      { status: 403, headers: { "Cache-Control": "private, no-store" } },
    );
  }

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
  return transferJsonResponse(await reconcileRetailTransfer(transferId, accessToken));
}
