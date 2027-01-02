import {
  isCorporateOrgUuid,
  parseMandate,
  validateCreateMandateInput,
} from "@corebank/api-contracts/corporate-org";
import {
  callCorporateService,
  corporateErrorResponse,
  jsonNoStore,
} from "@/lib/corporate-approval-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function POST(
  request: Request,
  context: { params: Promise<{ organizationId: string; membershipId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { organizationId, membershipId } = await context.params;
  if (!isCorporateOrgUuid(organizationId) || !isCorporateOrgUuid(membershipId)) {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }

  let rawBody: unknown;
  try {
    rawBody = (await request.json()) as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) return jsonNoStore({ error: "validation_failed" }, 400);
    throw error;
  }
  const payload = validateCreateMandateInput(rawBody);
  if (!payload) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callCorporateService(
    `/v1/organizations/${organizationId}/members/${membershipId}/mandates`,
    token,
    { method: "POST", body: payload },
  );
  if (!result.ok) return corporateErrorResponse(result);

  const created = parseMandate(result.payload);
  if (!created) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(created, 201);
}
