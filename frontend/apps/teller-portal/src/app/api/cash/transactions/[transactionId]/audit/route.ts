import { isCashUuid } from "@corebank/api-contracts/teller-cash";
import {
  cashErrorResponse,
  callCashService,
  jsonNoStore,
  resolveCashBranchId,
} from "@/lib/cash-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  context: { params: Promise<{ transactionId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const branchId = resolveCashBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const { transactionId } = await context.params;
  if (!isCashUuid(transactionId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callCashService(
    `/v1/cash/transactions/${transactionId}/audit?branchId=${branchId}`,
    token,
    { method: "GET" },
  );
  if (!result.ok) return cashErrorResponse(result);
  return jsonNoStore({ items: Array.isArray(result.payload) ? result.payload : [] }, 200);
}
