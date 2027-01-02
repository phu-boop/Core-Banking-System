import { NextResponse } from "next/server";
import { sameOriginMutation } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";
import { isUuid } from "@/lib/backend-api";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function PATCH(request: Request, context: { params: Promise<{ scheduleId: string }> }) {
  if (!sameOriginMutation(request)) {
    return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
  }
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });
  const { scheduleId } = await context.params;
  if (!isUuid(scheduleId)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  if (typeof body !== "object" || body === null || Array.isArray(body)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  const configured = process.env.TRANSFER_API_BASE_URL;
  if (!configured) return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
  try {
    const upstream = await fetch(`${configured.replace(/\/+$/, "")}/v1/scheduled-transfers/${scheduleId}`, {
      method: "PATCH",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json", Accept: "application/json" },
      body: JSON.stringify(body),
      cache: "no-store",
      signal: AbortSignal.timeout(8_000),
    });
    const payload = await upstream.json().catch(() => null);
    if (!upstream.ok) return NextResponse.json({ error: "unavailable" }, { status: upstream.status, headers: NO_STORE });
    return NextResponse.json(payload, { status: 200, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}

export async function DELETE(request: Request, context: { params: Promise<{ scheduleId: string }> }) {
  if (!sameOriginMutation(request)) {
    return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
  }
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });
  const { scheduleId } = await context.params;
  if (!isUuid(scheduleId)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  const configured = process.env.TRANSFER_API_BASE_URL;
  if (!configured) return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
  try {
    const upstream = await fetch(`${configured.replace(/\/+$/, "")}/v1/scheduled-transfers/${scheduleId}`, {
      method: "DELETE",
      headers: { Authorization: `Bearer ${token}`, Accept: "application/json" },
      cache: "no-store",
      signal: AbortSignal.timeout(8_000),
    });
    if (!upstream.ok) return NextResponse.json({ error: "unavailable" }, { status: upstream.status, headers: NO_STORE });
    return new NextResponse(null, { status: 204, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
