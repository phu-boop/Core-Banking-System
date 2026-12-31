import {
  isUuid,
  parseApprovalPolicy,
  parseApprovalPolicyList,
  validateCreatePolicyInput,
} from "@corebank/api-contracts/corporate-approval";
import {
  callCorporateService,
  corporateErrorResponse,
  jsonNoStore,
} from "@/lib/corporate-approval-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function GET(
  request: Request,
  { params }: { params: Promise<{ organizationId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { organizationId } = await params;
  if (!isUuid(organizationId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const opType = new URL(request.url).searchParams.get("operationType")?.trim();
  const suffix = opType ? `?operationType=${encodeURIComponent(opType)}` : "";
  const result = await callCorporateService(
    `/v1/organizations/${organizationId}/approval-policies${suffix}`,
    token,
  );
  if (!result.ok) return corporateErrorResponse(result);
  const parsed = parseApprovalPolicyList(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}

export async function POST(
  request: Request,
  { params }: { params: Promise<{ organizationId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { organizationId } = await params;
  if (!isUuid(organizationId)) return jsonNoStore({ error: "validation_failed" }, 400);

  let input: unknown;
  try {
    input = await request.json() as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) return jsonNoStore({ error: "validation_failed" }, 400);
    throw error;
  }
  const payload = validateCreatePolicyInput(input);
  if (!payload) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callCorporateService(
    `/v1/organizations/${organizationId}/approval-policies`,
    token,
    { method: "POST", body: payload },
  );
  if (!result.ok) return corporateErrorResponse(result);
  const parsed = parseApprovalPolicy(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed, 201);
}
