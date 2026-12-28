import { NextRequest, NextResponse } from "next/server";

const PROVISIONER_BASE = process.env.IDENTITY_PROVISIONER_API_BASE_URL ?? "http://localhost:8084";

export async function POST(
  request: NextRequest,
  { params }: { params: Promise<{ requestId: string }> },
): Promise<NextResponse> {
  const { requestId } = await params;
  const idempotencyKey = request.headers.get("Idempotency-Key") ?? "";
  const correlationId = request.headers.get("X-Correlation-Id") ?? crypto.randomUUID();

  let body: unknown;
  try {
    body = await request.json() as unknown;
  } catch {
    return NextResponse.json({ error: "invalid_request" }, { status: 400 });
  }

  try {
    const upstream = await fetch(
      `${PROVISIONER_BASE}/v1/user-provisioning/self-registration/${encodeURIComponent(requestId)}/verify-otp`,
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "Accept": "application/json",
          "Idempotency-Key": idempotencyKey,
          "X-Correlation-Id": correlationId,
        },
        body: JSON.stringify(body),
      },
    );

    const payload: unknown = await upstream.json().catch(() => null);
    return NextResponse.json(payload, { status: upstream.status });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503 });
  }
}
