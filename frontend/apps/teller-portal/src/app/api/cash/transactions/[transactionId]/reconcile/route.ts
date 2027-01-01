import { isCashUuid, parseCashTransaction } from "@corebank/api-contracts/teller-cash";
import { callCashService, cashErrorResponse, jsonNoStore, resolveCashBranchId } from "@/lib/cash-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ transactionId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const branchId = resolveCashBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);
  const { transactionId } = await params;
  if (!isCashUuid(transactionId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callCashService(
    `/v1/cash/transactions/${transactionId}/reconcile?branchId=${encodeURIComponent(branchId)}`,
    token,
    { method: "POST" },
  );
  if (!result.ok) return cashErrorResponse(result);
  const parsed = parseCashTransaction(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
