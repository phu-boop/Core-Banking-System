const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

export const NOTIFICATION_INBOX_UPDATED_EVENT = "notification-inbox-updated";

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function countUnreadNotifications(notifications) {
  return notifications.filter((notification) => notification.readAt === null).length;
}

export function formatUnreadNotificationCount(count) {
  if (!Number.isSafeInteger(count) || count <= 0) {
    return null;
  }
  return count > 99 ? "99+" : String(count);
}

export function buildNotificationEndpoint(baseUrl, path, query = {}) {
  const endpoint = new URL(baseUrl);
  endpoint.pathname = `${endpoint.pathname.replace(/\/+$/, "")}${path}`;
  for (const [key, value] of Object.entries(query)) {
    endpoint.searchParams.set(key, String(value));
  }
  return endpoint.toString();
}

function parseInboxItem(value) {
  if (
    !isRecord(value) ||
    typeof value.notificationId !== "string" ||
    !uuidPattern.test(value.notificationId) ||
    value.templateCode !== "TRANSFER_FAILED" ||
    value.resourceType !== "TRANSFER" ||
    typeof value.resourceId !== "string" ||
    !uuidPattern.test(value.resourceId) ||
    value.failureCode !== "INSUFFICIENT_FUNDS" ||
    typeof value.correlationId !== "string" ||
    typeof value.createdAt !== "string" ||
    Number.isNaN(Date.parse(value.createdAt)) ||
    (value.readAt !== null &&
      (typeof value.readAt !== "string" || Number.isNaN(Date.parse(value.readAt))))
  ) {
    return null;
  }

  return {
    notificationId: value.notificationId,
    templateCode: value.templateCode,
    resourceType: value.resourceType,
    resourceId: value.resourceId,
    failureCode: value.failureCode,
    correlationId: value.correlationId,
    createdAt: value.createdAt,
    readAt: value.readAt,
  };
}

function parsePayload(payload, method) {
  if (method === "GET") {
    if (!Array.isArray(payload)) {
      return null;
    }
    const notifications = payload.map(parseInboxItem);
    return notifications.every(Boolean) ? notifications : null;
  }
  return parseInboxItem(payload);
}

async function parseResponse(response, method) {
  if (response.status === 401) return { status: "unauthorized" };
  if (response.status === 403) return { status: "forbidden" };
  if (response.status === 404) return { status: "not-found" };
  if (response.status === 400 || response.status === 422) {
    return { status: "validation-failed" };
  }
  if (response.status === 503) return { status: "unavailable" };
  if (response.status === 502) return { status: "invalid-response" };
  if (!response.ok) return { status: "unavailable" };

  let payload;
  try {
    payload = await response.json();
  } catch (error) {
    if (error instanceof SyntaxError) {
      return { status: "invalid-response" };
    }
    throw error;
  }

  const parsed = parsePayload(payload, method);
  if (parsed === null) {
    return { status: "invalid-response" };
  }
  return method === "GET"
    ? { status: "ok", notifications: parsed }
    : { status: "ok", notification: parsed };
}

function isTimeout(error) {
  return error instanceof TypeError ||
    (error instanceof DOMException && error.name === "TimeoutError");
}

export async function requestNotificationApi(
  url,
  accessToken,
  { method = "GET" } = {},
  request = fetch,
) {
  try {
    const response = await request(url, {
      method,
      headers: {
        Accept: "application/json",
        Authorization: `Bearer ${accessToken}`,
      },
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(10000),
    });
    return await parseResponse(response, method);
  } catch (error) {
    if (isTimeout(error)) {
      return { status: "unavailable" };
    }
    throw error;
  }
}

export async function requestNotificationProxy(
  request = fetch,
  { method = "GET", notificationId, limit = 50 } = {},
) {
  const path = method === "GET"
    ? `/api/notifications?limit=${encodeURIComponent(String(limit))}`
    : `/api/notifications/${encodeURIComponent(notificationId)}/read`;
  try {
    const response = await request(path, {
      method,
      headers: { Accept: "application/json" },
      credentials: "same-origin",
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(12000),
    });
    return await parseResponse(response, method);
  } catch (error) {
    if (isTimeout(error)) {
      return { status: "unavailable" };
    }
    throw error;
  }
}

export function notificationResultResponse(result) {
  const response = {
    ok: [200, result.status === "ok" && "notifications" in result
      ? result.notifications
      : result.status === "ok"
        ? result.notification
        : null],
    unauthorized: [401, { error: "unauthorized" }],
    forbidden: [403, { error: "forbidden" }],
    "not-found": [404, { error: "not_found" }],
    "validation-failed": [400, { error: "validation_failed" }],
    unavailable: [503, { error: "unavailable" }],
    "configuration-missing": [503, { error: "configuration_missing" }],
    "invalid-response": [502, { error: "invalid_response" }],
  }[result.status];
  if (!response) {
    throw new TypeError(`Unsupported notification API state: ${result.status}`);
  }
  return { status: response[0], body: response[1] };
}
