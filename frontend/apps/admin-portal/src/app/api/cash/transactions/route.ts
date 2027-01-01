import { parseCashPage } from "@corebank/api-contracts/teller-cash";
import { callCashService, cashErrorResponse, jsonNoStore, resolveCashBranchId } from "@/lib/cash-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const branchId = resolveCashBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const { searchParams } = new URL(request.url);
  const status = searchParams.get("status") ?? "PENDING_APPROVAL";
  const query = new URLSearchParams({ branchId, status, page: "0", size: "50" });

  const result = await callCashService(`/v1/cash/transactions?${query.toString()}`, token);
  if (!result.ok) return cashErrorResponse(result);
  const parsed = parseCashPage(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
