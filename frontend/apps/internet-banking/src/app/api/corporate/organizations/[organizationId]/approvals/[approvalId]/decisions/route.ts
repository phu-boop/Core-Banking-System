import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { NextResponse } from "next/server";
import { isUuid, sameOriginMutation } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function POST(
  request: Request,
  context: { params: Promise<{ organizationId: string; approvalId: string }> },
) {
  if (!sameOriginMutation(request)) {
    return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
  }
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });
  const { organizationId, approvalId } = await context.params;
  if (!isUuid(organizationId) || !isUuid(approvalId)) {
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
  let body: { decision?: unknown; comment?: unknown };
  try {
    body = (await request.json()) as typeof body;
  } catch {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  if (body.decision !== "APPROVE" && body.decision !== "REJECT") {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  try {
    const res = await fetch(
      new URL(
        `${base.pathname.replace(/\/+$/, "")}/v1/organizations/${organizationId}/approval-requests/${approvalId}/decisions`,
        base.origin,
      ),
      {
        method: "POST",
        headers: {
          Accept: "application/json, application/problem+json",
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`,
          "X-Correlation-Id": crypto.randomUUID(),
        },
        body: JSON.stringify({
          decision: body.decision,
          ...(typeof body.comment === "string" && body.comment.trim() ? { comment: body.comment.trim() } : {}),
        }),
        cache: "no-store",
        redirect: "error",
        signal: AbortSignal.timeout(8_000),
      },
    );
    const payload = (await res.json().catch(() => null)) as unknown;
    if (!res.ok) {
      return NextResponse.json(
        { error: res.status === 403 ? "forbidden" : res.status === 409 ? "conflict" : "unavailable" },
        { status: res.status, headers: NO_STORE },
      );
    }
    return NextResponse.json(payload, { status: 200, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
