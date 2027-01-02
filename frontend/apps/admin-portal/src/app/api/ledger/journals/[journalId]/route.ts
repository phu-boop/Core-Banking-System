import { isUuid } from "@corebank/api-contracts/account-opening";
import { jsonNoStore, proxyLedgerOps } from "@/lib/ledger-ops-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  context: { params: Promise<{ journalId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { journalId } = await context.params;
  if (!isUuid(journalId)) return jsonNoStore({ error: "validation_failed" }, 400);
  return proxyLedgerOps(`/internal/ledger/journals/${journalId}`, token, { method: "GET" });
}
