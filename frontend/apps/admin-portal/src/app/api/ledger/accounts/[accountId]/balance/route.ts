import { NextResponse } from "next/server";
import { isUuid } from "@corebank/api-contracts/account-opening";
import { proxyLedgerOps } from "@/lib/ledger-ops-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  context: { params: Promise<{ accountId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) {
    return NextResponse.json(
      { error: "unauthorized" },
      { status: 401, headers: { "Cache-Control": "private, no-store" } },
    );
  }
  const { accountId } = await context.params;
  if (!isUuid(accountId)) {
    return NextResponse.json(
      { error: "validation_failed" },
      { status: 400, headers: { "Cache-Control": "private, no-store" } },
    );
  }
  return proxyLedgerOps(`/internal/ledger/accounts/${accountId}/balance`, token);
}
