import { NextResponse } from "next/server";
import { isUuid } from "@corebank/api-contracts/account-opening";
import { proxyNotificationInbox } from "@/lib/notification-inbox-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

const NO_STORE = { "Cache-Control": "private, no-store" };

export async function POST(
  request: Request,
  context: { params: Promise<{ notificationId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return NextResponse.json({ error: "forbidden" }, { status: 403, headers: NO_STORE });
  }
  const token = await getServerAccessToken();
  if (!token) {
    return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE });
  }
  const { notificationId } = await context.params;
  if (!isUuid(notificationId)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: NO_STORE });
  }
  return proxyNotificationInbox(`/v1/notifications/${notificationId}/read`, token, { method: "POST" });
}
