import { isPaymentUuid } from "@corebank/api-contracts/payment-ops";
import { isSameOriginMutation, jsonNoStore, proxyPaymentOps } from "@/lib/payment-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function POST(
  request: Request,
  context: { params: Promise<{ paymentId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { paymentId } = await context.params;
  if (!isPaymentUuid(paymentId)) return jsonNoStore({ error: "validation_failed" }, 400);

  return proxyPaymentOps(`/internal/payments/${paymentId}/reconcile`, token, { method: "POST" });
}
