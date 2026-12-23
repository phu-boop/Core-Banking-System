export type NotificationInboxItem = {
  notificationId: string;
  templateCode: "TRANSFER_FAILED";
  resourceType: "TRANSFER";
  resourceId: string;
  failureCode: "INSUFFICIENT_FUNDS";
  correlationId: string;
  createdAt: string;
  readAt: string | null;
};

export type NotificationApiError =
  | { status: "unauthorized" }
  | { status: "forbidden" }
  | { status: "not-found" }
  | { status: "validation-failed" }
  | { status: "configuration-missing" }
  | { status: "unavailable" }
  | { status: "invalid-response" };

export type NotificationListResult =
  | { status: "ok"; notifications: NotificationInboxItem[] }
  | NotificationApiError;

export type NotificationReadResult =
  | { status: "ok"; notification: NotificationInboxItem }
  | NotificationApiError;

export const NOTIFICATION_INBOX_UPDATED_EVENT: "notification-inbox-updated";

export function countUnreadNotifications(
  notifications: readonly NotificationInboxItem[],
): number;
export function formatUnreadNotificationCount(count: number): string | null;

export function buildNotificationEndpoint(
  baseUrl: URL,
  path: string,
  query?: Record<string, string | number>,
): string;

export function requestNotificationApi(
  url: string,
  accessToken: string,
  options?: { method?: "GET" },
  request?: typeof fetch,
): Promise<NotificationListResult>;
export function requestNotificationApi(
  url: string,
  accessToken: string,
  options: { method: "POST" },
  request?: typeof fetch,
): Promise<NotificationReadResult>;

export function requestNotificationProxy(
  request?: typeof fetch,
  options?: { method?: "GET"; limit?: number },
): Promise<NotificationListResult>;
export function requestNotificationProxy(
  request: typeof fetch,
  options: { method: "POST"; notificationId: string },
): Promise<NotificationReadResult>;

export function notificationResultResponse(
  result: NotificationListResult | NotificationReadResult,
): { status: number; body: NotificationInboxItem[] | NotificationInboxItem | { error: string } };
