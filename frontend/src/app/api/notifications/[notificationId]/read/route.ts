import { NextResponse } from "next/server";
import { markNotificationRead } from "@/lib/notification-api";
import { notificationResultResponse } from "@/lib/notification-api-core.mjs";
import {
  getTransferAccessToken,
  isSameOriginTransferRequest,
} from "@/lib/transfer-route";

const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

export async function POST(
  request: Request,
  context: { params: Promise<{ notificationId: string }> },
) {
  if (!isSameOriginTransferRequest(request)) {
    return response({ status: "forbidden" });
  }
  const { notificationId } = await context.params;
  if (!uuidPattern.test(notificationId)) {
    return response({ status: "not-found" });
  }
  const accessToken = await getTransferAccessToken();
  if (!accessToken) {
    return response({ status: "unauthorized" });
  }
  const mapped = notificationResultResponse(
    await markNotificationRead(notificationId, accessToken),
  );
  return NextResponse.json(mapped.body, {
    status: mapped.status,
    headers: { "Cache-Control": "private, no-store" },
  });
}

function response(result: Parameters<typeof notificationResultResponse>[0]) {
  const mapped = notificationResultResponse(result);
  return NextResponse.json(mapped.body, {
    status: mapped.status,
    headers: { "Cache-Control": "private, no-store" },
  });
}
