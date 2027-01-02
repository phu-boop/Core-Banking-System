import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { NextResponse } from "next/server";
import { isUuid, sameOriginMutation } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function PATCH(
  request: Request,
  context: { params: Promise<{ scheduleId: string }> },
) {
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
  let base: URL;
  try {
    base = validateSecureUrl(configured, "TRANSFER_API_BASE_URL", process.env.NODE_ENV === "production");
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
    }
    throw error;
  }
  let body: { status?: unknown };
  try {
    body = (await request.json()) as typeof body;
  } catch {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  if (body.status !== "ACTIVE" && body.status !== "PAUSED" && body.status !== "CANCELLED") {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  try {
    const res = await fetch(
      new URL(`${base.pathname.replace(/\/+$/, "")}/v1/scheduled-transfers/${scheduleId}/status`, base.origin),
      {
        method: "PATCH",
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Type": "application/json",
          Accept: "application/json",
        },
        body: JSON.stringify({ status: body.status }),
        cache: "no-store",
        redirect: "error",
        signal: AbortSignal.timeout(8_000),
      },
    );
    const payload = (await res.json().catch(() => null)) as unknown;
    if (!res.ok) return NextResponse.json({ error: "unavailable" }, { status: res.status, headers: NO_STORE });
    return NextResponse.json(payload, { status: 200, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
