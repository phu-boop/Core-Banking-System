import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { NextResponse } from "next/server";
import { accountsInteraction } from "@/lib/bff-interactions.mjs";
import { callBackend, sameOriginMutation } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function GET() {
  const result = await accountsInteraction({ getToken: getServerAccessToken, backend: callBackend });
  return NextResponse.json(result.body, { status: result.status, headers: result.headers });
}

export async function POST(request: Request) {
  if (!sameOriginMutation(request)) {
    return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
  }
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });

  // Derive partyId strictly from Identity Service; never trust partyId from the browser.
  const identityConfigured = process.env.IDENTITY_SERVICE_BASE_URL ?? process.env.IDENTITY_API_BASE_URL;
  const accountConfigured = process.env.ACCOUNT_API_BASE_URL;
  if (!identityConfigured || !accountConfigured) {
    return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
  }

  let identityBase: URL;
  let accountBase: URL;
  try {
    identityBase = validateSecureUrl(
      identityConfigured,
      "IDENTITY_API_BASE_URL",
      process.env.NODE_ENV === "production",
    );
    accountBase = validateSecureUrl(
      accountConfigured,
      "ACCOUNT_API_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
    }
    throw error;
  }

  let accountNumber = "";
  try {
    const raw = (await request.json().catch(() => ({}))) as { accountNumber?: unknown };
    if (typeof raw?.accountNumber === "string") {
      accountNumber = raw.accountNumber.trim();
    }
  } catch {
    accountNumber = "";
  }
  if (accountNumber.length > 64) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }

  const correlationId = crypto.randomUUID();
  const idempotencyKey = request.headers.get("Idempotency-Key")?.trim() || `ib-open-${crypto.randomUUID()}`;

  try {
    const meRes = await fetch(new URL(`${identityBase.pathname.replace(/\/+$/, "")}/v1/identity/me`, identityBase.origin), {
      headers: { Accept: "application/json", Authorization: `Bearer ${token}`, "X-Correlation-Id": correlationId },
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
    });
    if (!meRes.ok) {
      return NextResponse.json(
        { error: meRes.status === 401 ? "unauthorized" : "forbidden" },
        { status: meRes.status, headers: NO_STORE },
      );
    }
    const principal = (await meRes.json()) as { partyId?: string | null };
    if (!principal?.partyId) {
      return NextResponse.json(
        { error: "forbidden", detail: "Tài khoản chưa liên kết hồ sơ khách hàng (partyId)." },
        { status: 403, headers: NO_STORE },
      );
    }

    const createRes = await fetch(
      new URL(`${accountBase.pathname.replace(/\/+$/, "")}/v1/accounts`, accountBase.origin),
      {
        method: "POST",
        headers: {
          Accept: "application/json, application/problem+json",
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`,
          "Idempotency-Key": idempotencyKey,
          "X-Correlation-Id": correlationId,
        },
        body: JSON.stringify({
          partyId: principal.partyId,
          accountNumber: accountNumber || `VND-${Date.now()}-${Math.floor(Math.random() * 900 + 100)}`,
        }),
        cache: "no-store",
        redirect: "error",
        signal: AbortSignal.timeout(8_000),
      },
    );
    const payload = (await createRes.json().catch(() => null)) as unknown;
    if (!createRes.ok) {
      return NextResponse.json(
        payload ?? { error: createRes.status === 403 ? "forbidden" : "unavailable" },
        { status: createRes.status, headers: NO_STORE },
      );
    }
    return NextResponse.json(payload, { status: 201, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
