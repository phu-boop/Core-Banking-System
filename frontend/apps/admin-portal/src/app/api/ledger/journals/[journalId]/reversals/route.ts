import { isUuid } from "@corebank/api-contracts/account-opening";
import { auth } from "@/auth";
import { isSameOriginMutation, jsonNoStore, proxyLedgerOps } from "@/lib/ledger-ops-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function POST(
  request: Request,
  context: { params: Promise<{ journalId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const session = await auth();
  const actor = session?.user?.email ?? session?.user?.name ?? "admin-portal";

  const { journalId } = await context.params;
  if (!isUuid(journalId)) return jsonNoStore({ error: "validation_failed" }, 400);

  let rawBody: unknown;
  try {
    rawBody = (await request.json()) as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) return jsonNoStore({ error: "validation_failed" }, 400);
    throw error;
  }
  if (typeof rawBody !== "object" || rawBody === null || Array.isArray(rawBody)) {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }
  const body = rawBody as { transactionId?: unknown; reasonCode?: unknown; operationKey?: unknown };
  const transactionId = typeof body.transactionId === "string" ? body.transactionId.trim() : "";
  const reasonCode = typeof body.reasonCode === "string" ? body.reasonCode.trim() : "";
  const operationKey = typeof body.operationKey === "string" ? body.operationKey.trim() : "";
  if (!isUuid(transactionId) || !reasonCode || reasonCode.length > 64 || !operationKey || operationKey.length > 128) {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }

  return proxyLedgerOps(`/internal/ledger/journals/${journalId}/reversals`, token, {
    method: "POST",
    actor,
    body: { transactionId, reasonCode, operationKey },
  });
}
