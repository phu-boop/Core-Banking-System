import { NextResponse } from "next/server";
import { listNotifications } from "@/lib/notification-api";
import { notificationResultResponse } from "@/lib/notification-api-core.mjs";
import {
  getTransferAccessToken,
  isSameOriginTransferRequest,
} from "@/lib/transfer-route";

export async function GET(request: Request) {
  if (!isSameOriginTransferRequest(request)) {
    return NextResponse.json(
      { error: "forbidden" },
      { status: 403, headers: { "Cache-Control": "private, no-store" } },
    );
  }
  const accessToken = await getTransferAccessToken();
  if (!accessToken) {
    return response({ status: "unauthorized" });
  }

  const rawLimit = new URL(request.url).searchParams.get("limit") ?? "50";
  if (!/^(?:[1-9]\d?)$|^100$/.test(rawLimit)) {
    return response({ status: "validation-failed" });
  }
  return response(await listNotifications(accessToken, Number(rawLimit)));
}

function response(result: Parameters<typeof notificationResultResponse>[0]) {
  const mapped = notificationResultResponse(result);
  return NextResponse.json(mapped.body, {
    status: mapped.status,
    headers: { "Cache-Control": "private, no-store" },
  });
}
