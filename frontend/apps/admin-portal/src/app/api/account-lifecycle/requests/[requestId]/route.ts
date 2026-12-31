import { isUuid } from "@corebank/api-contracts/account-lifecycle";
import {
  callLifecycleService,
  jsonNoStore,
  lifecycleRequestResponse,
} from "@/lib/account-lifecycle-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ requestId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { requestId } = await params;
  if (!isUuid(requestId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callLifecycleService(`/v1/account-lifecycle-requests/${requestId}`, token);
  return lifecycleRequestResponse(result);
}
