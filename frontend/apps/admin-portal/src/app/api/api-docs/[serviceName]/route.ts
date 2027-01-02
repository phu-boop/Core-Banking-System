import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { NextResponse } from "next/server";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };
const ALLOWED_SERVICES = new Set([
  "identity",
  "party",
  "branch",
  "corporate",
  "account",
  "ledger",
  "transfer",
  "payment",
  "audit",
  "notification",
  "reporting",
  "cash",
]);

export async function GET(
  _request: Request,
  context: { params: Promise<{ serviceName: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });

  const { serviceName } = await context.params;
  if (!ALLOWED_SERVICES.has(serviceName)) {
    return NextResponse.json({ error: "not_found" }, { status: 404, headers: NO_STORE });
  }

  const configured = process.env.API_DOCS_SERVICE_BASE_URL;
  if (!configured) return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });

  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "API_DOCS_SERVICE_BASE_URL",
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
      new URL(`${base.pathname.replace(/\/+$/, "")}/specs/${serviceName}`, base.origin),
      {
        headers: { Accept: "application/json" },
        cache: "no-store",
        redirect: "error",
        signal: AbortSignal.timeout(8_000),
      },
    );
    const payload = (await response.json().catch(() => null)) as unknown;
    if (!response.ok) {
      return NextResponse.json({ error: "unavailable" }, { status: response.status, headers: NO_STORE });
    }
    return NextResponse.json(payload, { status: 200, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
