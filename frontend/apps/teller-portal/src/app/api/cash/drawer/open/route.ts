import { isCashUuid } from "@corebank/api-contracts/teller-cash";
import {
  cashErrorResponse,
  callCashService,
  jsonNoStore,
  resolveCashBranchId,
} from "@/lib/cash-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function POST(request: Request) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const branchId = resolveCashBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  let rawBody: unknown;
  try {
    rawBody = (await request.json()) as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) return jsonNoStore({ error: "validation_failed" }, 400);
    throw error;
  }
  const glAccountId = typeof rawBody === "object" && rawBody !== null && "glAccountId" in rawBody
    ? String((rawBody as { glAccountId?: unknown }).glAccountId ?? "").trim()
    : "";
  if (!isCashUuid(glAccountId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callCashService(`/v1/cash/drawer/open?branchId=${branchId}`, token, {
    method: "POST",
    body: { glAccountId },
  });
  if (!result.ok) return cashErrorResponse(result);
  return jsonNoStore(result.payload, 200);
}
