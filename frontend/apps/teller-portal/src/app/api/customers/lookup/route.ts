import { validatePartyLookupQuery } from "@corebank/api-contracts/party-lookup";
import {
  callPartyLookupService,
  configuredPartyLookupBranchId,
  jsonNoStore,
  partyLookupResponse,
} from "@/lib/party-lookup-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const branchId = configuredPartyLookupBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const url = new URL(request.url);
  const query = validatePartyLookupQuery(Object.fromEntries(url.searchParams.entries()));
  if (!query) return jsonNoStore({ error: "validation_failed" }, 400);

  const backendQuery = new URLSearchParams({
    branchId,
    limit: String(query.limit),
  });
  if (query.q) backendQuery.set("q", query.q);
  if (query.partyType) backendQuery.set("partyType", query.partyType);
  if (query.status) backendQuery.set("status", query.status);

  const result = await callPartyLookupService(
    `/v1/customers?${backendQuery.toString()}`,
    token,
  );
  return partyLookupResponse(result);
}
