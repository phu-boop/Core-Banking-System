import "server-only";
import {
  requestNotificationApi,
} from "./notification-api-core.mjs";
import { validateSecureUrl } from "./secure-url.mjs";

function notificationEndpoint(path: string): string | null {
  const configuredBaseUrl = process.env.NOTIFICATION_API_BASE_URL;
  if (!configuredBaseUrl) {
    return null;
  }
  const baseUrl = validateSecureUrl(
    configuredBaseUrl,
    "NOTIFICATION_API_BASE_URL",
    process.env.NODE_ENV === "production",
  );
  baseUrl.pathname = `${baseUrl.pathname.replace(/\/+$/, "")}${path}`;
  return baseUrl.toString();
}

export async function listNotifications(accessToken: string, limit: number) {
  const endpoint = notificationEndpoint(
    `/v1/notifications?limit=${encodeURIComponent(String(limit))}`,
  );
  if (!endpoint) {
    return { status: "configuration-missing" } as const;
  }
  return requestNotificationApi(endpoint, accessToken);
}

export async function markNotificationRead(
  notificationId: string,
  accessToken: string,
) {
  const endpoint = notificationEndpoint(
    `/v1/notifications/${encodeURIComponent(notificationId)}/read`,
  );
  if (!endpoint) {
    return { status: "configuration-missing" } as const;
  }
  return requestNotificationApi(endpoint, accessToken, { method: "POST" });
}
