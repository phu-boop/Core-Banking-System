import { isBranchUuid, parseBranch } from "@corebank/api-contracts/branch";
import { branchErrorResponse, callBranchService, jsonNoStore } from "@/lib/branch-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ branchId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { branchId } = await params;
  if (!isBranchUuid(branchId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callBranchService(`/v1/branches/${branchId}`, token);
  if (!result.ok) return branchErrorResponse(result);

  const parsed = parseBranch(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
