import { NextResponse } from "next/server";
import { backendErrorBody, callBackend, isUuid, sameOriginMutation } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function POST(request: Request) {
  if (!sameOriginMutation(request)) {
    return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
  }
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });

  const branchId = process.env.TRANSFER_PROCESSING_BRANCH_ID?.trim();
  if (!branchId || !isUuid(branchId)) {
    return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: NO_STORE });
  }

  let raw: { sourceAccountId?: unknown; destinationAccountId?: unknown; amount?: unknown };
  try {
    raw = (await request.json()) as typeof raw;
  } catch {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }

  const sourceAccountId = typeof raw.sourceAccountId === "string" ? raw.sourceAccountId.trim() : "";
  const destinationAccountId = typeof raw.destinationAccountId === "string" ? raw.destinationAccountId.trim() : "";
  const amount = typeof raw.amount === "string" ? raw.amount.trim() : "";
  if (
    !isUuid(sourceAccountId) ||
    !isUuid(destinationAccountId) ||
    sourceAccountId === destinationAccountId ||
    !/^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/.test(amount) ||
    BigInt(amount.replace(".", "")) <= 0n
  ) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }

  const idempotencyKey = request.headers.get("Idempotency-Key")?.trim() || `p2p-${crypto.randomUUID()}`;
  const result = await callBackend("TRANSFER_API_BASE_URL", "/v1/transfers/p2p", token, {
    method: "POST",
    idempotencyKey,
    body: {
      operationType: "INTERNAL",
      sourceAccountId,
      destinationAccountId,
      processingBranchId: branchId,
      amount,
    },
  });
  if (!result.ok) {
    return NextResponse.json(backendErrorBody(result), { status: result.status, headers: NO_STORE });
  }
  return NextResponse.json(result.payload, { status: 200, headers: NO_STORE });
}
