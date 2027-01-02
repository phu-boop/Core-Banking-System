import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { NextResponse } from "next/server";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function GET() {
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });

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

  try {
    const response = await fetch(
      new URL(`${base.pathname.replace(/\/+$/, "")}/v1/organizations/current`, base.origin),
      {
        headers: {
          Accept: "application/json, application/problem+json",
          Authorization: `Bearer ${token}`,
          "X-Correlation-Id": crypto.randomUUID(),
        },
        cache: "no-store",
        redirect: "error",
        signal: AbortSignal.timeout(8_000),
      },
    );
    const payload = (await response.json().catch(() => null)) as unknown;
    if (!response.ok) {
      return NextResponse.json(
        { error: response.status === 401 ? "unauthorized" : response.status === 403 ? "forbidden" : "unavailable" },
        { status: response.status, headers: NO_STORE },
      );
    }
    return NextResponse.json({ items: Array.isArray(payload) ? payload : [] }, { status: 200, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
