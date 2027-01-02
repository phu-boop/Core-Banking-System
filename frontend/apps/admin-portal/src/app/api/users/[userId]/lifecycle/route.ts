import { NextResponse } from "next/server";
import { isUuid } from "@corebank/api-contracts/user-provisioning";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function POST(
  request: Request,
  context: { params: Promise<{ userId: string }> },
) {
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
  const { userId } = await context.params;
  if (!isUuid(userId)) return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });

  let body: { action?: unknown };
  try {
    body = await request.json();
  } catch {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  if (!["DISABLE", "LOCK", "UNLOCK"].includes(String(body.action))) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  const action = String(body.action).toLowerCase();
  const configured = process.env.IDENTITY_SERVICE_BASE_URL;
  if (!configured) return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });

  try {
    const upstream = await fetch(
      `${configured.replace(/\/+$/, "")}/internal/v1/identity/users/${userId}/${action}`,
      {
        method: "POST",
        headers: {
          Accept: "application/json",
          Authorization: `Bearer ${token}`,
          "X-Correlation-Id": crypto.randomUUID(),
        },
        cache: "no-store",
        signal: AbortSignal.timeout(8_000),
      },
    );
    const payload = await upstream.json().catch(() => null);
    if (!upstream.ok) {
      return NextResponse.json(
        { error: upstream.status === 403 ? "forbidden" : "unavailable" },
        { status: upstream.status, headers: NO_STORE },
      );
    }
    return NextResponse.json(payload, { status: 200, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
