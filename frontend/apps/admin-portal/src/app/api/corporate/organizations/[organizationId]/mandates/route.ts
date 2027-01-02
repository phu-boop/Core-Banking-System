import {
  isCorporateOrgUuid,
  parseMandateList,
} from "@corebank/api-contracts/corporate-org";
import {
  callCorporateService,
  corporateErrorResponse,
  jsonNoStore,
} from "@/lib/corporate-approval-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  context: { params: Promise<{ organizationId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { organizationId } = await context.params;
  if (!isCorporateOrgUuid(organizationId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callCorporateService(`/v1/organizations/${organizationId}/mandates`, token, {
    method: "GET",
  });
  if (!result.ok) return corporateErrorResponse(result);

  const list = parseMandateList(result.payload);
  if (!list) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore({ items: list }, 200);
}
