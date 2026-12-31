import {
  isUuid,
  validateIdempotencyKey,
  validateLifecycleDecisionInput,
} from "@corebank/api-contracts/account-lifecycle";
import {
  callLifecycleService,
  jsonNoStore,
  lifecycleRequestResponse,
} from "@/lib/account-lifecycle-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ requestId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { requestId } = await params;
  if (!isUuid(requestId)) return jsonNoStore({ error: "validation_failed" }, 400);
  const idempotencyKey = validateIdempotencyKey(request.headers.get("Idempotency-Key"));
  if (!idempotencyKey) return jsonNoStore({ error: "validation_failed" }, 400);

  let input: unknown;
  try {
    input = await request.json() as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) return jsonNoStore({ error: "validation_failed" }, 400);
    throw error;
  }
  const payload = validateLifecycleDecisionInput(input);
  if (!payload) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callLifecycleService(
    `/v1/account-lifecycle-requests/${requestId}/decisions`,
    token,
    { method: "POST", body: payload, idempotencyKey },
  );
  return lifecycleRequestResponse(result);
}
