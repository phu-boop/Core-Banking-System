import { validateStaffAccountQuery } from "@corebank/api-contracts/staff-account";
import {
  configuredStaffAccountBranchId,
  jsonNoStore,
  proxyStaffAccountLookup,
} from "@/lib/staff-account-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const branchId = configuredStaffAccountBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const url = new URL(request.url);
  const query = validateStaffAccountQuery(Object.fromEntries(url.searchParams.entries()));
  if (!query) return jsonNoStore({ error: "validation_failed" }, 400);

  const params = new URLSearchParams({
    branchId,
    page: String(query.page),
    size: String(query.size),
  });
  if (query.partyId) params.set("partyId", query.partyId);
  if (query.status) params.set("status", query.status);
  if (query.q) params.set("q", query.q);

  return proxyStaffAccountLookup(`/v1/staff/accounts?${params.toString()}`, token);
}
