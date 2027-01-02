import { isUuid } from "@corebank/api-contracts/account-opening";
import { jsonNoStore, proxyNotificationOps } from "@/lib/notification-ops-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  context: { params: Promise<{ notificationId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { notificationId } = await context.params;
  if (!isUuid(notificationId)) return jsonNoStore({ error: "validation_failed" }, 400);
  return proxyNotificationOps(`/internal/notifications/${notificationId}/attempts`, token, { method: "GET" });
}
