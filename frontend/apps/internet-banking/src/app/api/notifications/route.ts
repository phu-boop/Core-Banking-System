import { NextResponse } from "next/server";
import { parseNotifications } from "@corebank/api-contracts";
import { backendErrorBody, callBackend } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

const noStore = { "Cache-Control": "private, no-store" };

export async function GET(request: Request) {
  const rawLimit = new URL(request.url).searchParams.get("limit") ?? "50";
  if (!/^(?:[1-9]\d?|100)$/.test(rawLimit)) {
    return NextResponse.json({ error: "validation_failed" }, { status: 400, headers: noStore });
  }
  const token = await getServerAccessToken();
  if (!token) return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: noStore });
  const result = await callBackend("NOTIFICATION_API_BASE_URL", `/v1/notifications?limit=${rawLimit}`, token);
  if (!result.ok) return NextResponse.json(backendErrorBody(result), { status: result.status, headers: noStore });
  const notifications = parseNotifications(result.payload);
  if (!notifications) return NextResponse.json({ error: "invalid_response" }, { status: 502, headers: noStore });
  return NextResponse.json({ notifications }, { headers: noStore });
}
