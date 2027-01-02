import { NextResponse } from "next/server";
import { validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { getServerAccessToken } from "@/lib/server-session";
import { isUuid } from "@corebank/api-contracts/user-provisioning";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });
  const url = new URL(request.url);
  const status = url.searchParams.get("status")?.trim() ?? "";
  const page = url.searchParams.get("page") ?? "0";
  const size = url.searchParams.get("size") ?? "50";

  const targets = [
    ["notification", process.env.NOTIFICATION_API_BASE_URL, "/internal/notifications/outbox"],
    ["transfer", process.env.TRANSFER_API_BASE_URL, "/internal/v1/outbox/transfer-events"],
  ] as const;

  const groups = await Promise.all(targets.map(async ([service, configured, path]) => {
    if (!configured) return { service, items: [], total: 0, error: "configuration_missing" };
    try {
      const base = validateSecureUrl(configured, `${service.toUpperCase()}_API_BASE_URL`, process.env.NODE_ENV === "production");
      const target = new URL(
        `${base.pathname.replace(/\/+$/, "")}${path}?${new URLSearchParams({
          ...(status ? { status } : {}),
          page,
          size,
        }).toString()}`,
        base.origin,
      );
      const upstream = await fetch(target, {
        method: "GET",
        headers: { Authorization: `Bearer ${token}`, Accept: "application/json" },
        cache: "no-store",
        redirect: "error",
        signal: AbortSignal.timeout(8_000),
      });
      if (!upstream.ok) return { service, items: [], total: 0, error: `upstream_${upstream.status}` };
      const payload = await upstream.json() as { items?: unknown[]; total?: number };
      return {
        service,
        items: Array.isArray(payload.items) ? payload.items : [],
        total: typeof payload.total === "number" ? payload.total : 0,
      };
    } catch {
      return { service, items: [], total: 0, error: "unavailable" };
    }
  }));

  return NextResponse.json({ checkedAt: new Date().toISOString(), groups }, { status: 200, headers: NO_STORE });
}

export async function POST(request: Request) {
  const origin = request.headers.get("origin");
  try {
    if (!origin || !process.env.AUTH_URL
        || new URL(origin).origin !== new URL(process.env.AUTH_URL).origin) {
      return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
    }
  } catch {
    return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
  }
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });
  let body: { service?: unknown; eventId?: unknown };
  try {
    body = await request.json();
  } catch {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  if ((body.service !== "notification" && body.service !== "transfer")
      || typeof body.eventId !== "string"
      || !isUuid(body.eventId)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }

  const configured = body.service === "notification"
    ? process.env.NOTIFICATION_API_BASE_URL
    : process.env.TRANSFER_API_BASE_URL;
  if (!configured) return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });

  const path = body.service === "notification"
    ? `/internal/notifications/outbox/${encodeURIComponent(body.eventId)}/replay`
    : `/internal/v1/outbox/transfer-events/${encodeURIComponent(body.eventId)}/replay`;
  try {
    const base = validateSecureUrl(configured, body.service === "notification" ? "NOTIFICATION_API_BASE_URL" : "TRANSFER_API_BASE_URL", process.env.NODE_ENV === "production");
    const upstream = await fetch(new URL(`${base.pathname.replace(/\/+$/, "")}${path}`, base.origin), {
      method: "POST",
      headers: { Authorization: `Bearer ${token}`, Accept: "application/json" },
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
    });
    if (!upstream.ok) {
      return NextResponse.json({ error: upstream.status === 409 ? "conflict" : "unavailable" }, { status: upstream.status, headers: NO_STORE });
    }
    return NextResponse.json({ replayed: true }, { status: 200, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
