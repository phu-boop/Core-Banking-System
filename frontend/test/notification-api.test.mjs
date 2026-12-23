import assert from "node:assert/strict";
import test from "node:test";
import {
  buildNotificationEndpoint,
  countUnreadNotifications,
  formatUnreadNotificationCount,
  notificationResultResponse,
  requestNotificationApi,
  requestNotificationProxy,
} from "../src/lib/notification-api-core.mjs";

const item = {
  notificationId: "8f464760-ab10-4587-88ae-7f13f3c494f5",
  templateCode: "TRANSFER_FAILED",
  resourceType: "TRANSFER",
  resourceId: "52b1b3b3-51e1-4b6b-8a2c-482af08e7504",
  failureCode: "INSUFFICIENT_FUNDS",
  correlationId: "62e4929f-db7f-4da2-870a-eac6879f12f2",
  createdAt: "2026-12-16T04:24:00Z",
  readAt: null,
};

test("counts only unread notifications", () => {
  const readItem = { ...item, notificationId: "e5b7a571-d590-4d18-80c2-7f86dddc04c0", readAt: "2026-12-17T10:00:00Z" };

  assert.equal(countUnreadNotifications([item, readItem]), 1);
  assert.equal(countUnreadNotifications([]), 0);
});

test("formats unread counts with a hidden zero and capped label", () => {
  assert.equal(formatUnreadNotificationCount(0), null);
  assert.equal(formatUnreadNotificationCount(1), "1");
  assert.equal(formatUnreadNotificationCount(99), "99");
  assert.equal(formatUnreadNotificationCount(100), "99+");
});

test("notification endpoint keeps query parameters out of the path", () => {
  assert.equal(
    buildNotificationEndpoint(
      new URL("http://localhost:8088/api/"),
      "/v1/notifications",
      { limit: 50 },
    ),
    "http://localhost:8088/api/v1/notifications?limit=50",
  );
});

test("notification API validates inbox response before exposing it", async () => {
  const result = await requestNotificationApi(
    "https://notification.test/v1/notifications",
    "access-token",
    {},
    async () => new Response(JSON.stringify([item]), { status: 200 }),
  );

  assert.deepEqual(result, { status: "ok", notifications: [item] });
});

test("notification API strips fields outside the inbox contract", async () => {
  const result = await requestNotificationApi(
    "https://notification.test/v1/notifications",
    "access-token",
    {},
    async () => new Response(JSON.stringify([{ ...item, recipientRef: "other-user" }]), {
      status: 200,
    }),
  );

  assert.deepEqual(result, { status: "ok", notifications: [item] });
});

test("notification read proxy uses same-origin API path and maps status", async () => {
  let requestedPath;
  const result = await requestNotificationProxy(
    async (path) => {
      requestedPath = path;
      return new Response(JSON.stringify(item), { status: 200 });
    },
    { method: "POST", notificationId: item.notificationId },
  );

  assert.equal(requestedPath, `/api/notifications/${item.notificationId}/read`);
  assert.deepEqual(result, { status: "ok", notification: item });
  assert.deepEqual(notificationResultResponse(result), { status: 200, body: item });
});
