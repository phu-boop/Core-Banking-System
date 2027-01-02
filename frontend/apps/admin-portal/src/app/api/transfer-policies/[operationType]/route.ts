import { NextResponse } from "next/server";
import { isSameOriginMutation, getServerAccessToken } from "@/lib/server-session";
import { proxyTransferPolicy } from "@/lib/transfer-policy-api";

const NO_STORE = { "Cache-Control": "private, no-store" };
const ALLOWED_TYPES = new Set(["INTERNAL", "INTERBANK", "CORPORATE_OUTBOUND"]);

export async function PUT(
  request: Request,
  context: { params: Promise<{ operationType: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
  }
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });

  const { operationType } = await context.params;
  const normalized = operationType.toUpperCase();
  if (!ALLOWED_TYPES.has(normalized)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }

  let body: unknown;
  try {
    body = (await request.json()) as unknown;
  } catch {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  if (typeof body !== "object" || body === null || Array.isArray(body)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }

  return proxyTransferPolicy(`/v1/transfer-policies/${normalized}`, token, {
    method: "PUT",
    body,
  });
}
