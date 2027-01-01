import { isCashUuid, parseCashReceipt } from "@corebank/api-contracts/teller-cash";
import { callCashService, cashErrorResponse, jsonNoStore, resolveCashBranchId } from "@/lib/cash-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ receiptId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const branchId = resolveCashBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);
  const { receiptId } = await params;
  if (!isCashUuid(receiptId)) return jsonNoStore({ error: "validation_failed" }, 400);

  let reason: string | undefined;
  try {
    const body = (await request.json()) as { reason?: unknown };
    if (typeof body?.reason === "string" && body.reason.trim()) reason = body.reason.trim().slice(0, 255);
  } catch {
    // Optional body
  }

  const result = await callCashService(
    `/v1/cash/receipts/${receiptId}/reprint?branchId=${encodeURIComponent(branchId)}`,
    token,
    { method: "POST", body: reason ? { reason } : {} },
  );
  if (!result.ok) return cashErrorResponse(result);
  const parsed = parseCashReceipt(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
