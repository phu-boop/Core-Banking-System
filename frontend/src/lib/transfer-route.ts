import { getToken } from "next-auth/jwt";
import { headers } from "next/headers";
import { NextResponse } from "next/server";
import {
  isAllowedTransferOrigin,
  transferResultResponse,
} from "./transfer-route-core.mjs";
import type { TransferApiResult } from "./transfer-api-core.mjs";

export async function getTransferAccessToken(): Promise<string | null> {
  const secret = process.env.AUTH_SECRET;
  if (!secret) {
    throw new Error("AUTH_SECRET must be set in the frontend environment.");
  }
  const token = await getToken({
    req: { headers: await headers() },
    secret,
  });
  return typeof token?.accessToken === "string" ? token.accessToken : null;
}

export function isSameOriginTransferRequest(request: Request): boolean {
  return isAllowedTransferOrigin(
    request.headers.get("origin"),
    process.env.AUTH_URL,
  );
}

export function transferJsonResponse(result: TransferApiResult): NextResponse {
  const mapped = transferResultResponse(result);
  return NextResponse.json(mapped.body, {
    status: mapped.status,
    headers: { "Cache-Control": "private, no-store" },
  });
}
