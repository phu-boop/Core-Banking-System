import { NextResponse } from "next/server";
import {
  parseRetailHistoryPage,
  validateRetailHistoryQuery,
} from "@corebank/api-contracts/retail-history";
import {
  backendErrorBody,
  internalTransferInteraction,
} from "@/lib/bff-interactions.mjs";
import { callBackend } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });

  const url = new URL(request.url);
  const query = validateRetailHistoryQuery(Object.fromEntries(url.searchParams.entries()));
  if (!query) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }

  const params = new URLSearchParams({
    page: String(query.page),
    size: String(query.size),
  });
  if (query.accountId) params.set("accountId", query.accountId);
  if (query.status) params.set("status", query.status);
  if (query.from) params.set("from", query.from);
  if (query.to) params.set("to", query.to);

  const result = await callBackend(
    "TRANSFER_API_BASE_URL",
    `/v1/transfers/internal?${params.toString()}`,
    token,
  );
  if (!result.ok) {
    return NextResponse.json(backendErrorBody(result), { status: result.status, headers: NO_STORE });
  }
  const page = parseRetailHistoryPage(result.payload);
  if (!page) {
    return NextResponse.json({ error: "invalid_response" }, { status: 502, headers: NO_STORE });
  }
  return NextResponse.json(page, { status: 200, headers: NO_STORE });
}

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
