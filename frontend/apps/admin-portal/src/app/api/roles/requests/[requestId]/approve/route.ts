import { isRoleUuid, parseRoleRequest } from "@corebank/api-contracts/role-management";
import {
  callIdentityProvisioner,
  errorResponse,
  jsonNoStore,
} from "@/lib/provisioning-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function POST(
  request: Request,
  context: { params: Promise<{ requestId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { requestId } = await context.params;
  if (!isRoleUuid(requestId)) return jsonNoStore({ error: "validation_failed" }, 400);

  let rawBody: unknown;
  try {
    rawBody = (await request.json()) as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) return jsonNoStore({ error: "validation_failed" }, 400);
    throw error;
  }
  const payloadHash = typeof rawBody === "object" && rawBody !== null && "payloadHash" in rawBody
    ? String((rawBody as { payloadHash?: unknown }).payloadHash ?? "").trim()
    : "";
  if (!payloadHash) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callIdentityProvisioner(
    `/internal/v1/provisioning/requests/${requestId}/approve`,
    token,
    { method: "POST", body: { payloadHash } },
  );
  if (!result.ok) return errorResponse(result);

  const parsed = parseRoleRequest(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed, 200);
}
