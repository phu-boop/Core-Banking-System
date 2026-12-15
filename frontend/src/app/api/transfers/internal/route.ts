import { NextResponse } from "next/server";
import { submitRetailTransfer } from "@/lib/transfer-api";
import { getSafeJwtDiagnostics } from "@/lib/transfer-route-core.mjs";
import {
  getTransferAccessToken,
  isSameOriginTransferRequest,
  transferJsonResponse,
} from "@/lib/transfer-route";

export async function POST(request: Request) {
  if (!isSameOriginTransferRequest(request)) {
    return NextResponse.json(
      { error: "forbidden" },
      { status: 403, headers: { "Cache-Control": "private, no-store" } },
    );
  }

  const accessToken = await getTransferAccessToken();
  if (!accessToken) {
    console.warn("[transfer-api] Auth.js session has no access token");
    return transferJsonResponse({ status: "unauthorized" });
  }

  const idempotencyKey = request.headers.get("Idempotency-Key")?.trim();
  if (!idempotencyKey || idempotencyKey.length > 255) {
    return transferJsonResponse({ status: "validation-failed" });
  }

  let command: unknown;
  try {
    command = await request.json();
  } catch (error) {
    if (error instanceof SyntaxError) {
      return transferJsonResponse({ status: "validation-failed" });
    }
    throw error;
  }

  const result = await submitRetailTransfer(command, accessToken, idempotencyKey);
  if (result.status === "unauthorized") {
    console.warn(
      "[transfer-api] Transfer Service rejected access token; unverified JWT metadata:",
      getSafeJwtDiagnostics(accessToken),
    );
  }
  return transferJsonResponse(result);
}
