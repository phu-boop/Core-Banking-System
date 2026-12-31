import { isUuid } from "@corebank/api-contracts/account-opening";
import {
  accountOpeningRequestResponse,
  callAccountOpeningService,
  jsonNoStore,
} from "@/lib/account-opening-api";
import { getServerAccessToken } from "@/lib/server-session";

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
