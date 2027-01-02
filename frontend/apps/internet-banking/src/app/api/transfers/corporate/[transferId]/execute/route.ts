import { isTransferUuid, parseCorporateTransfer } from "@corebank/api-contracts/corporate-transfer";
import {
  callTransferService,
  corporateTransferErrorResponse,
  isSameOriginMutation,
  jsonNoStore,
} from "@/lib/corporate-transfer-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function POST(
  request: Request,
  context: { params: Promise<{ transferId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { transferId } = await context.params;
  if (!isTransferUuid(transferId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callTransferService(`/v1/transfers/${transferId}/execute`, token, {
    method: "POST",
    correlationId: request.headers.get("X-Correlation-ID") ?? undefined,
  });
  if (!result.ok) return corporateTransferErrorResponse(result);

  const parsed = parseCorporateTransfer(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed, 200);
}
