import { isPaymentUuid } from "@corebank/api-contracts/payment-ops";
import { jsonNoStore, proxyPaymentOps } from "@/lib/payment-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  context: { params: Promise<{ paymentId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { paymentId } = await context.params;
  if (!isPaymentUuid(paymentId)) return jsonNoStore({ error: "validation_failed" }, 400);

  return proxyPaymentOps(`/internal/payments/${paymentId}`, token, { method: "GET" });
}
