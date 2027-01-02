import { NextResponse } from "next/server";
import { isSameOriginMutation, proxyNotificationOps } from "@/lib/notification-ops-api";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });
  const url = new URL(request.url);
  const status = url.searchParams.get("status")?.trim() ?? "";
  const channel = url.searchParams.get("channel")?.trim() ?? "";
  const templateCode = url.searchParams.get("templateCode")?.trim() ?? "";
  const page = url.searchParams.get("page") ?? "0";
  const size = url.searchParams.get("size") ?? "50";
  const qs = new URLSearchParams({
    ...(status ? { status } : {}),
    ...(channel ? { channel } : {}),
    ...(templateCode ? { templateCode } : {}),
    page,
    size,
  });
  return proxyNotificationOps(`/internal/notifications?${qs}`, token);
}

export async function POST(request: Request) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
  }
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });

  let raw: { recipientRef?: unknown; templateCode?: unknown; channel?: unknown; notificationKey?: unknown };
  try {
    raw = (await request.json()) as typeof raw;
  } catch {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  const recipientRef = typeof raw.recipientRef === "string" ? raw.recipientRef.trim() : "";
  const templateCode = typeof raw.templateCode === "string" ? raw.templateCode.trim() : "";
  const channel = typeof raw.channel === "string" ? raw.channel.trim().toUpperCase() : "EMAIL";
  if (!recipientRef || !templateCode || !channel) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  const notificationKey =
    typeof raw.notificationKey === "string" && raw.notificationKey.trim()
      ? raw.notificationKey.trim()
      : `ops-${crypto.randomUUID()}`;

  return proxyNotificationOps("/internal/notifications", token, {
    method: "POST",
    body: {
      notificationKey,
      recipientRef,
      templateCode,
      channel,
      correlationId: crypto.randomUUID(),
    },
  });
}
