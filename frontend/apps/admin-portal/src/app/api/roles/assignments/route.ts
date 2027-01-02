import {
  isRoleUuid,
  parseRoleAssignmentList,
} from "@corebank/api-contracts/role-management";
import {
  callIdentityProvisioner,
  errorResponse,
  jsonNoStore,
} from "@/lib/provisioning-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const userId = new URL(request.url).searchParams.get("userId")?.trim() ?? "";
  if (!isRoleUuid(userId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callIdentityProvisioner(
    `/internal/v1/provisioning/assignments?userId=${encodeURIComponent(userId)}`,
    token,
    { method: "GET" },
  );
  if (!result.ok) return errorResponse(result);

  const parsed = parseRoleAssignmentList(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore({ items: parsed }, 200);
}
