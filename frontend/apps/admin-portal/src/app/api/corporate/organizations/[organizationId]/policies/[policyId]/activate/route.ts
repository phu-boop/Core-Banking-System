import { isUuid, parseApprovalPolicy } from "@corebank/api-contracts/corporate-approval";
import {
  callCorporateService,
  corporateErrorResponse,
  jsonNoStore,
} from "@/lib/corporate-approval-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ organizationId: string; policyId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { organizationId, policyId } = await params;
  if (!isUuid(organizationId) || !isUuid(policyId)) {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }

  const result = await callCorporateService(
    `/v1/organizations/${organizationId}/approval-policies/${policyId}/activate`,
    token,
    { method: "POST" },
  );
  if (!result.ok) return corporateErrorResponse(result);
  const parsed = parseApprovalPolicy(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
