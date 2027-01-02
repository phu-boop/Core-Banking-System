import { NextResponse } from "next/server";
import { proxyTransferPolicy } from "@/lib/transfer-policy-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET() {
  const token = await getServerAccessToken();
  if (!token) {
    return NextResponse.json(
      { error: "unauthorized" },
      { status: 401, headers: { "Cache-Control": "private, no-store" } },
    );
  }
  return proxyTransferPolicy("/v1/transfer-policies", token);
}
