import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { NextResponse } from "next/server";
import { isUuid } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function GET(
  request: Request,
  context: { params: Promise<{ organizationId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });
  const { organizationId } = await context.params;
  if (!isUuid(organizationId)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  const configured = process.env.CORPORATE_SERVICE_BASE_URL;
  if (!configured) return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
  let base: URL;
  try {
    base = validateSecureUrl(configured, "CORPORATE_SERVICE_BASE_URL", process.env.NODE_ENV === "production");
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
    }
    throw error;
  }
  const status = new URL(request.url).searchParams.get("status") ?? "";
  const qs = status ? `?status=${encodeURIComponent(status)}` : "";
  try {
    const res = await fetch(
      new URL(`${base.pathname.replace(/\/+$/, "")}/v1/organizations/${organizationId}/approval-requests${qs}`, base.origin),
      { headers: { Accept: "application/json", Authorization: `Bearer ${token}` }, cache: "no-store", redirect: "error", signal: AbortSignal.timeout(8_000) },
    );
    const payload = (await res.json().catch(() => null)) as unknown;
    if (!res.ok) return NextResponse.json({ error: res.status === 403 ? "forbidden" : "unavailable" }, { status: res.status, headers: NO_STORE });
    return NextResponse.json({ items: Array.isArray(payload) ? payload : [] }, { status: 200, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
