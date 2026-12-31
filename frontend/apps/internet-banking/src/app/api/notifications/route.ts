import { NextResponse } from "next/server";
import { notificationsInteraction } from "@/lib/bff-interactions.mjs";
import { callBackend } from "@/lib/backend-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const rawLimit = new URL(request.url).searchParams.get("limit") ?? "50";
  const result = await notificationsInteraction({
    getToken: getServerAccessToken,
    rawLimit,
    backend: callBackend,
  });
  return NextResponse.json(result.body, { status: result.status, headers: result.headers });
}
