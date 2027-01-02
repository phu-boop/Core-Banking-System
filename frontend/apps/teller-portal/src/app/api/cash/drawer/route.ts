import {
  cashErrorResponse,
  callCashService,
  jsonNoStore,
  resolveCashBranchId,
} from "@/lib/cash-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET() {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const branchId = resolveCashBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const result = await callCashService(`/v1/cash/drawer?branchId=${branchId}`, token, {
    method: "GET",
  });
  if (!result.ok) return cashErrorResponse(result);
  return jsonNoStore(result.payload, 200);
}
