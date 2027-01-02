import { NextResponse } from "next/server";
import { backendErrorBody, callBackend } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };
const ALLOWED_TYPES = new Set(["INTERNAL", "INTERBANK", "CORPORATE_OUTBOUND"]);

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });

  const params = new URL(request.url).searchParams;
  const operationType = (params.get("operationType") ?? "").trim().toUpperCase();
  const amount = (params.get("amount") ?? "").trim();
  if (!ALLOWED_TYPES.has(operationType) || !/^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/.test(amount)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }

  const query = new URLSearchParams({ operationType, amount }).toString();
  const result = await callBackend("TRANSFER_API_BASE_URL", `/v1/transfer-policies/quote?${query}`, token);
  if (!result.ok) {
    return NextResponse.json(backendErrorBody(result), { status: result.status, headers: NO_STORE });
  }
  return NextResponse.json(result.payload, { status: 200, headers: NO_STORE });
}
