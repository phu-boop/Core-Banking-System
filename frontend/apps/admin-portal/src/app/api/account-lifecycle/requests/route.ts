import { validateLifecycleListQuery } from "@corebank/api-contracts/account-lifecycle";
import {
  callLifecycleService,
  configuredLifecycleBranchId,
  jsonNoStore,
  lifecycleListResponse,
} from "@/lib/account-lifecycle-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const branchId = configuredLifecycleBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const url = new URL(request.url);
  const query = validateLifecycleListQuery(Object.fromEntries(url.searchParams.entries()));
  if (!query) return jsonNoStore({ error: "validation_failed" }, 400);

  const backendQuery = new URLSearchParams({
    branchId,
    page: String(query.page),
    size: String(query.size),
  });
  if (query.status) backendQuery.set("status", query.status);

  const result = await callLifecycleService(
    `/v1/account-lifecycle-requests?${backendQuery.toString()}`,
    token,
  );
  return lifecycleListResponse(result, branchId);
}
