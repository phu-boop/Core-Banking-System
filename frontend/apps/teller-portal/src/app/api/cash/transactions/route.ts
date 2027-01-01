import { parseCashPage } from "@corebank/api-contracts/teller-cash";
import { callCashService, cashErrorResponse, jsonNoStore, resolveCashBranchId } from "@/lib/cash-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const branchId = resolveCashBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const { searchParams } = new URL(request.url);
  const query = new URLSearchParams({ branchId });
  const type = searchParams.get("type");
  const status = searchParams.get("status");
  const page = searchParams.get("page") ?? "0";
  const size = searchParams.get("size") ?? "20";
  if (type === "DEPOSIT" || type === "WITHDRAWAL") query.set("type", type);
  if (status && /^[A-Z_]+$/.test(status)) query.set("status", status);
  if (/^\d+$/.test(page)) query.set("page", page);
  if (/^\d+$/.test(size)) query.set("size", String(Math.max(1, Math.min(Number(size), 100))));

  const result = await callCashService(`/v1/cash/transactions?${query.toString()}`, token);
  if (!result.ok) return cashErrorResponse(result);
  const parsed = parseCashPage(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
