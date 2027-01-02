import { NextResponse } from "next/server";
import { backendErrorBody, callBackend, sameOriginMutation } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function GET() {
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });
  const result = await callBackend("TRANSFER_API_BASE_URL", "/v1/scheduled-transfers", token);
  if (!result.ok) {
    return NextResponse.json(backendErrorBody(result), { status: result.status, headers: NO_STORE });
  }
  return NextResponse.json({ items: Array.isArray(result.payload) ? result.payload : [] }, { status: 200, headers: NO_STORE });
}

export async function POST(request: Request) {
  if (!sameOriginMutation(request)) {
    return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
  }
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });
  let body: unknown;
  try {
    body = (await request.json()) as unknown;
  } catch {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  const result = await callBackend("TRANSFER_API_BASE_URL", "/v1/scheduled-transfers", token, {
    method: "POST",
    body,
  });
  if (!result.ok) {
    return NextResponse.json(backendErrorBody(result), { status: result.status, headers: NO_STORE });
  }
  return NextResponse.json(result.payload, { status: 201, headers: NO_STORE });
}
