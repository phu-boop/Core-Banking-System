import { jsonNoStore, proxyLedgerOps } from "@/lib/ledger-ops-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  context: { params: Promise<{ operationKey: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { operationKey } = await context.params;
  const trimmed = operationKey.trim();
  if (!trimmed || trimmed.length > 128) return jsonNoStore({ error: "validation_failed" }, 400);
  return proxyLedgerOps(`/internal/ledger/operations/${encodeURIComponent(trimmed)}`, token, {
    method: "GET",
  });
}
