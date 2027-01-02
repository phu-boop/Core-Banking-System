import { NextResponse } from "next/server";
import { proxyTransferPolicy } from "@/lib/transfer-policy-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) {
    return NextResponse.json(
      { error: "unauthorized" },
      { status: 401, headers: { "Cache-Control": "private, no-store" } },
    );
  }
  const sp = new URL(request.url).searchParams;
  const op = (sp.get("operationType") ?? "").trim().toUpperCase();
  const query = new URLSearchParams({ limit: "25" });
  if (op === "INTERNAL" || op === "INTERBANK" || op === "CORPORATE_OUTBOUND") {
    query.set("operationType", op);
  }
  return proxyTransferPolicy(`/v1/transfer-policies/audit?${query.toString()}`, token);
}
