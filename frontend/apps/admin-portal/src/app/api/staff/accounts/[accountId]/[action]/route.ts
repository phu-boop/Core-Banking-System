import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { NextResponse } from "next/server";
import { isUuid } from "@corebank/api-contracts/account-opening";
import { auth } from "@/auth";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };
const ALLOWED_ACTIONS = new Set(["block", "unblock"]);

export async function POST(
  request: Request,
  context: { params: Promise<{ accountId: string; action: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
  }
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });

  const { accountId, action } = await context.params;
  if (!isUuid(accountId) || !ALLOWED_ACTIONS.has(action)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }

  const configured = process.env.ACCOUNT_API_BASE_URL;
  if (!configured) return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });

  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "ACCOUNT_API_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
    }
    throw error;
  }

  let reason = "";
  try {
    const raw = (await request.json().catch(() => ({}))) as { reason?: unknown };
    if (typeof raw?.reason === "string") reason = raw.reason.trim().slice(0, 255);
  } catch {
    reason = "";
  }

  const session = await auth();
  const actor = session?.user?.email ?? session?.user?.name ?? "admin-portal";

  try {
    const response = await fetch(
      new URL(`${base.pathname.replace(/\/+$/, "")}/v1/accounts/${accountId}/${action}`, base.origin),
      {
        method: "POST",
        headers: {
          Accept: "application/json, application/problem+json",
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`,
          "X-Actor": actor,
          "X-Correlation-Id": crypto.randomUUID(),
        },
        body: JSON.stringify(reason ? { reason } : {}),
        cache: "no-store",
        redirect: "error",
        signal: AbortSignal.timeout(8_000),
      },
    );
    const payload = (await response.json().catch(() => null)) as unknown;
    if (!response.ok) {
      return NextResponse.json(
        {
          error: response.status === 403 ? "forbidden" : response.status === 409 ? "conflict" : "unavailable",
          ...(payload && typeof payload === "object" && "detail" in payload ? { detail: payload.detail } : {}),
        },
        { status: response.status, headers: NO_STORE },
      );
    }
    return NextResponse.json(payload, { status: 200, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
