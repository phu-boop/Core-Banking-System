import { isCashUuid, parseCashReceipt } from "@corebank/api-contracts/teller-cash";
import { callCashService, cashErrorResponse, jsonNoStore, resolveCashBranchId } from "@/lib/cash-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ receiptId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const branchId = resolveCashBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);
  const { receiptId } = await params;
  if (!isCashUuid(receiptId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callCashService(
    `/v1/cash/receipts/${receiptId}?branchId=${encodeURIComponent(branchId)}`,
    token,
  );
  if (!result.ok) return cashErrorResponse(result);
  const parsed = parseCashReceipt(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
