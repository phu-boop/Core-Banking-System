import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { NextResponse } from "next/server";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });

  const branchId = (process.env.PARTY_BRANCH_ID ?? process.env.USER_PROVISIONING_BRANCH_ID ?? "").trim();
  const configured = process.env.PARTY_SERVICE_BASE_URL;
  if (!configured || !branchId) {
    return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
  }

  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "PARTY_SERVICE_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
    }
    throw error;
  }

  const sp = new URL(request.url).searchParams;
  const displayName = (sp.get("displayName") ?? "").trim();
  const partyType = (sp.get("partyType") ?? "INDIVIDUAL").trim().toUpperCase();
  const nationalIdHash = (sp.get("nationalIdHash") ?? "").trim();
  if (!displayName || (partyType !== "INDIVIDUAL" && partyType !== "ORGANIZATION")) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }

  const query = new URLSearchParams({ branchId, displayName, partyType });
  if (nationalIdHash) query.set("nationalIdHash", nationalIdHash);

  try {
    const response = await fetch(
      new URL(`${base.pathname.replace(/\/+$/, "")}/v1/customers/duplicates?${query.toString()}`, base.origin),
      {
        headers: { Accept: "application/json", Authorization: `Bearer ${token}` },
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
