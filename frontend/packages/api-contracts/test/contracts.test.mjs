import test from "node:test";
import assert from "node:assert/strict";
import {
  countUnread,
  parseAccounts,
  parseNotifications,
  parsePostedBalance,
} from "../src/index.mjs";

const accountId = "11111111-1111-4111-8111-111111111111";
const notificationId = "22222222-2222-4222-8222-222222222222";
const transferId = "33333333-3333-4333-8333-333333333333";

test("validates account response entries rather than accepting partial data", () => {
  assert.deepEqual(parseAccounts({ accounts: [{
    accountId,
    maskedAccountNumber: "****1234",
    accountType: "SAVINGS",
    currency: "VND",
    status: "ACTIVE",
  }] }), [{
    accountId,
    maskedAccountNumber: "****1234",
    accountType: "SAVINGS",
    currency: "VND",
    status: "ACTIVE",
  }]);
  assert.equal(parseAccounts({ accounts: [{ accountId, status: "ACTIVE" }] }), null);
});

test("binds a posted balance to the expected account and currency", () => {
  const balance = { accountId, currency: "VND", postedBalance: "1.25", asOf: "2025-01-02T03:04:05Z" };
  assert.equal(parsePostedBalance(balance, accountId, "VND")?.postedBalance, "1.25");
  assert.equal(parsePostedBalance(balance, "44444444-4444-4444-8444-444444444444", "VND"), null);
  assert.equal(parsePostedBalance(balance, accountId, "USD"), null);
});

test("counts only unread valid inbox notifications", () => {
  const notifications = parseNotifications([
    {
      notificationId,
      templateCode: "TRANSFER_FAILED",
      resourceType: "TRANSFER",
      resourceId: transferId,
      failureCode: "INSUFFICIENT_FUNDS",
      createdAt: "2025-01-02T03:04:05Z",
      readAt: null,
    },
    {
      notificationId: "55555555-5555-4555-8555-555555555555",
      templateCode: "TRANSFER_FAILED",
      resourceType: "TRANSFER",
      resourceId: transferId,
      failureCode: "INSUFFICIENT_FUNDS",
      createdAt: "2025-01-02T03:04:05Z",
      readAt: "2025-01-02T04:04:05Z",
    },
  ]);
  assert.ok(notifications);
  assert.equal(countUnread(notifications), 1);
  assert.equal(parseNotifications([{ notificationId: "invalid" }]), null);
});
