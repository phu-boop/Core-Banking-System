import { NextRequest, NextResponse } from "next/server";
import { isUuid, isValidIdempotencyKey } from "@/lib/request-validation.mjs";

const PROVISIONER_BASE = process.env.IDENTITY_PROVISIONER_API_BASE_URL ?? "http://localhost:8084";

export async function POST(
  _request: NextRequest,
  { params }: { params: Promise<{ requestId: string }> },
): Promise<NextResponse> {
  const { requestId } = await params;
  if (!isUuid(requestId)) {
    return NextResponse.json({ error: "invalid_request" }, { status: 400 });
  }
  const idempotencyKey = _request.headers.get("Idempotency-Key")?.trim() ?? "";
  if (!isValidIdempotencyKey(idempotencyKey)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400 });
  }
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
