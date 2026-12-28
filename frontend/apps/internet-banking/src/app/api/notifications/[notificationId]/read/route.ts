import { NextResponse } from "next/server";
import { parseNotification } from "@corebank/api-contracts";
import { backendErrorBody, callBackend, isUuid, sameOriginMutation } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const noStore = { "Cache-Control": "private, no-store" };

export async function POST(
  request: Request,
  { params }: { params: Promise<{ notificationId: string }> },
) {
  if (!sameOriginMutation(request)) return NextResponse.json({ error: "forbidden" }, { status: 403, headers: noStore });
  const { notificationId } = await params;
  if (!isUuid(notificationId)) return NextResponse.json({ error: "not_found" }, { status: 404, headers: noStore });
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: noStore });
  const result = await callBackend("NOTIFICATION_API_BASE_URL", `/v1/notifications/${notificationId}/read`, token, { method: "POST" });
  if (!result.ok) return NextResponse.json(backendErrorBody(result), { status: result.status, headers: noStore });
  const notification = parseNotification(result.payload);
  if (!notification) return NextResponse.json({ error: "invalid_response" }, { status: 502, headers: noStore });
  return NextResponse.json({ notification }, { headers: noStore });
}
