import { isUuid } from "@corebank/api-contracts/user-provisioning";
import {
  callIdentityProvisioner,
  jsonNoStore,
  requestResponse,
} from "@/lib/provisioning-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ requestId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { requestId } = await params;
  if (!isUuid(requestId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callIdentityProvisioner(
    `/internal/v1/user-provisioning/requests/${requestId}`,
    token,
    { method: "GET" },
  );
  return requestResponse(result);
}
