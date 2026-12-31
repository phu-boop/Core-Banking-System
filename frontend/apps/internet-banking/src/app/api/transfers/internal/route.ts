import { NextResponse } from "next/server";
import { internalTransferInteraction } from "@/lib/bff-interactions.mjs";
import { callBackend } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function POST(request: Request) {
  const result = await internalTransferInteraction({
    getToken: getServerAccessToken,
    origin: request.headers.get("origin"),
    authUrl: process.env.AUTH_URL,
    getBody: () => request.json() as Promise<unknown>,
    idempotencyKey: request.headers.get("Idempotency-Key"),
    branchId: process.env.TRANSFER_PROCESSING_BRANCH_ID,
    backend: callBackend,
  });
  return NextResponse.json(result.body, { status: result.status, headers: result.headers });
}
