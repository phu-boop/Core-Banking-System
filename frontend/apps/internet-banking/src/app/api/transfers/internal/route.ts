import { NextResponse } from "next/server";
import { parseRetailTransfer } from "@corebank/api-contracts";
import { backendErrorBody, callBackend, isUuid, isValidTransferInput, sameOriginMutation } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const noStore = { "Cache-Control": "private, no-store" };

export async function POST(request: Request) {
  if (!sameOriginMutation(request)) return NextResponse.json({ error: "forbidden" }, { status: 403, headers: noStore });
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: noStore });

  const key = request.headers.get("Idempotency-Key")?.trim();
  if (!key || key.length > 255) return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: noStore });
  let input: unknown;
  try {
    input = await request.json() as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: noStore });
    throw error;
  }
  if (!isValidTransferInput(input)) return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: noStore });

  const branchId = process.env.TRANSFER_PROCESSING_BRANCH_ID;
  if (!branchId || !isUuid(branchId)) {
    return NextResponse.json({ error: "configuration_missing" }, { status: 503, headers: noStore });
  }
  const body = {
    operationType: "INTERNAL",
    sourceAccountId: input.sourceAccountId,
    destinationAccountId: input.destinationAccountId,
    processingBranchId: branchId,
    amount: input.amount,
    currency: "VND",
  };
  const result = await callBackend("TRANSFER_API_BASE_URL", "/v1/transfers/internal", token, {
    method: "POST",
    body,
    idempotencyKey: key,
  });
  if (!result.ok) return NextResponse.json(backendErrorBody(result), { status: result.status, headers: noStore });
  const transfer = parseRetailTransfer(result.payload);
  if (!transfer) return NextResponse.json({ error: "invalid_response" }, { status: 502, headers: noStore });
  return NextResponse.json({ transfer }, { status: result.status === 201 ? 201 : 200, headers: noStore });
}
