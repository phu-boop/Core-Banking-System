import { NextRequest, NextResponse } from "next/server";

const PROVISIONER_BASE = process.env.IDENTITY_PROVISIONER_API_BASE_URL ?? "http://localhost:8084";

export async function POST(
  _request: NextRequest,
  { params }: { params: Promise<{ requestId: string }> },
): Promise<NextResponse> {
  const { requestId } = await params;
  const idempotencyKey = crypto.randomUUID();
  const correlationId = crypto.randomUUID();

  try {
    const upstream = await fetch(
      `${PROVISIONER_BASE}/v1/user-provisioning/self-registration/${encodeURIComponent(requestId)}/resend-otp`,
      {
        method: "POST",
        headers: {
          "Accept": "application/json",
          "Idempotency-Key": idempotencyKey,
          "X-Correlation-Id": correlationId,
        },
      },
    );
    const payload: unknown = await upstream.json().catch(() => null);
    return NextResponse.json(payload, { status: upstream.status });
  } catch {
    return NextResponse.json({ error: "unavailable" }, { status: 503 });
  }
}
