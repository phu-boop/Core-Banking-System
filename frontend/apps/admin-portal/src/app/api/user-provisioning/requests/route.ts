import { validateListQuery } from "@corebank/api-contracts/user-provisioning";
import {
  callIdentityProvisioner,
  configuredBranchId,
  jsonNoStore,
  listResponse,
} from "@/lib/provisioning-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const branchId = configuredBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const url = new URL(request.url);
  const query = validateListQuery(Object.fromEntries(url.searchParams.entries()));
  if (!query) return jsonNoStore({ error: "validation_failed" }, 400);

  const backendQuery = new URLSearchParams({
    branchId,
    page: String(query.page),
    size: String(query.size),
  });
  if (query.status) backendQuery.set("status", query.status);

  const result = await callIdentityProvisioner(
    `/internal/v1/user-provisioning/requests?${backendQuery.toString()}`,
    token,
    { method: "GET" },
  );
  return listResponse(result, branchId);
}
