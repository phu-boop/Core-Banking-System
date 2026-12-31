import { NextResponse } from "next/server";
import { notificationReadInteraction } from "@/lib/bff-interactions.mjs";
import { callBackend } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ notificationId: string }> },
) {
  const { notificationId } = await params;
  const result = await notificationReadInteraction({
    getToken: getServerAccessToken,
    notificationId,
    origin: request.headers.get("origin"),
    authUrl: process.env.AUTH_URL,
    backend: callBackend,
  });
  return NextResponse.json(result.body, { status: result.status, headers: result.headers });
}
