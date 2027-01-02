import { isUuid } from "@corebank/api-contracts/account-opening";
import { isSameOriginMutation, jsonNoStore, proxyNotificationOps } from "@/lib/notification-ops-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function POST(
  request: Request,
  context: { params: Promise<{ notificationId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);
  const { notificationId } = await context.params;
  if (!isUuid(notificationId)) return jsonNoStore({ error: "validation_failed" }, 400);
  return proxyNotificationOps(`/internal/notifications/${notificationId}/deliver`, token, { method: "POST" });
}
