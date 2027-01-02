import { isUuid } from "@corebank/api-contracts/account-opening";
import { validateIdempotencyKey } from "@corebank/api-contracts/account-opening";
import {
  accountOpeningRequestResponse,
  callAccountOpeningService,
  jsonNoStore,
} from "@/lib/account-opening-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ requestId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { requestId } = await params;
  if (!isUuid(requestId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callAccountOpeningService(
    `/v1/account-opening-requests/${requestId}`,
    token,
    { method: "GET" },
  );
  return accountOpeningRequestResponse(result);
}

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

  const result = await callAccountOpeningService(
    `/v1/account-opening-requests/${requestId}/cancel`,
    token,
    { method: "POST", idempotencyKey },
  );
  return accountOpeningRequestResponse(result);
}
