import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { NextResponse } from "next/server";
import { isUuid } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function GET(
  _request: Request,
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
    base = validateSecureUrl(
      configured,
      "CORPORATE_SERVICE_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
    }
    throw error;
  }

  const prefix = base.pathname.replace(/\/+$/, "");
  const headers = {
    Accept: "application/json, application/problem+json",
    Authorization: `Bearer ${token}`,
    "X-Correlation-Id": crypto.randomUUID(),
  };

  try {
    const [membersRes, mandatesRes] = await Promise.all([
      fetch(new URL(`${prefix}/v1/organizations/${organizationId}/members/me`, base.origin), {
        headers,
        cache: "no-store",
        redirect: "error",
        signal: AbortSignal.timeout(8_000),
      }),
      fetch(new URL(`${prefix}/v1/organizations/${organizationId}/members/me/mandates`, base.origin), {
        headers,
        cache: "no-store",
        redirect: "error",
        signal: AbortSignal.timeout(8_000),
      }),
    ]);

    if (!membersRes.ok && !mandatesRes.ok) {
      return NextResponse.json({ error: "forbidden" }, { status: membersRes.status, headers: NO_STORE });
    }
    const memberships = membersRes.ok ? ((await membersRes.json().catch(() => [])) as unknown) : [];
    const mandates = mandatesRes.ok ? ((await mandatesRes.json().catch(() => [])) as unknown) : [];
    return NextResponse.json(
      {
        memberships: Array.isArray(memberships) ? memberships : [],
        mandates: Array.isArray(mandates) ? mandates : [],
      },
      { status: 200, headers: NO_STORE },
    );
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
