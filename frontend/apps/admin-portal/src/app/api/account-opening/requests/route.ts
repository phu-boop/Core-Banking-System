import { validateAccountOpeningListQuery } from "@corebank/api-contracts/account-opening";
import {
  accountOpeningListResponse,
  callAccountOpeningService,
  configuredAccountOpeningBranchId,
  jsonNoStore,
} from "@/lib/account-opening-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const branchId = configuredAccountOpeningBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const url = new URL(request.url);
  const query = validateAccountOpeningListQuery(Object.fromEntries(url.searchParams.entries()));
  if (!query) return jsonNoStore({ error: "validation_failed" }, 400);

  const backendQuery = new URLSearchParams({
    branchId,
    page: String(query.page),
    size: String(query.size),
  });
  if (query.status) backendQuery.set("status", query.status);

  const result = await callAccountOpeningService(
    `/v1/account-opening-requests?${backendQuery.toString()}`,
    token,
    { method: "GET" },
  );
  return accountOpeningListResponse(result, branchId);
}
