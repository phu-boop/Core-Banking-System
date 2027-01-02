import { NextResponse } from "next/server";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function GET(
  _request: Request,
  context: { params: Promise<{ requestId: string }> },
) {
  const { requestId } = await context.params;
  if (!requestId) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  const base = process.env.IDENTITY_PROVISIONER_API_BASE_URL ?? "http://localhost:8084";
  try {
    const upstream = await fetch(
      `${base}/v1/user-provisioning/self-registration/${encodeURIComponent(requestId)}/status`,
      { headers: { Accept: "application/json" }, cache: "no-store", signal: AbortSignal.timeout(8_000) },
    );
    const payload = await upstream.json().catch(() => null);
    return NextResponse.json(payload, { status: upstream.status, headers: NO_STORE });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503, headers: NO_STORE });
  }
}
