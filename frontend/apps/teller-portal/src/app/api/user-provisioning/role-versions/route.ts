import { parseRoleVersionOptions } from "@corebank/api-contracts/user-provisioning";
import {
  callIdentityProvisioner,
  configuredBranchId,
  errorResponse,
  jsonNoStore,
} from "@/lib/provisioning-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET() {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const branchId = configuredBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const backendQuery = new URLSearchParams({ branchId });
  const result = await callIdentityProvisioner(
    `/internal/v1/user-provisioning/role-versions?${backendQuery.toString()}`,
    token,
    { method: "GET" },
  );
  if (!result.ok) return errorResponse(result);

  const parsed = parseRoleVersionOptions(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
