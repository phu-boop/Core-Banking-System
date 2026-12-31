import { isUuid, parseApprovalRequestList } from "@corebank/api-contracts/corporate-approval";
import {
  callCorporateService,
  corporateErrorResponse,
  jsonNoStore,
} from "@/lib/corporate-approval-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ organizationId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { organizationId } = await params;
  if (!isUuid(organizationId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callCorporateService(
    `/v1/organizations/${organizationId}/approval-requests`,
    token,
  );
  if (!result.ok) return corporateErrorResponse(result);
  const parsed = parseApprovalRequestList(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
