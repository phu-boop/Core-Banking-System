import {
  isUuid,
  parseApprovalDecision,
  validateCorporateDecisionInput,
  validateIdempotencyKey,
} from "@corebank/api-contracts/corporate-approval";
import {
  callCorporateService,
  corporateErrorResponse,
  jsonNoStore,
} from "@/lib/corporate-approval-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ organizationId: string; approvalId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { organizationId, approvalId } = await params;
  if (!isUuid(organizationId) || !isUuid(approvalId)) {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }
  const idempotencyKey = validateIdempotencyKey(request.headers.get("Idempotency-Key"));
  if (!idempotencyKey) return jsonNoStore({ error: "validation_failed" }, 400);

  let input: unknown;
  try {
    input = await request.json() as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) return jsonNoStore({ error: "validation_failed" }, 400);
    throw error;
  }
  const payload = validateCorporateDecisionInput(input);
  if (!payload) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callCorporateService(
    `/v1/organizations/${organizationId}/approval-requests/${approvalId}/decisions`,
    token,
    { method: "POST", body: payload, idempotencyKey },
  );
  if (!result.ok) return corporateErrorResponse(result);
  const parsed = parseApprovalDecision(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
