const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const amountPattern = /^-?(?:0|[1-9]\d*)(?:\.\d{1,2})?$/;
const statuses = new Set(["ACCEPTED", "PROCESSING", "SETTLED", "FAILED"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function parseAccounts(payload) {
  if (!isRecord(payload) || !Array.isArray(payload.accounts)) return null;
  const accounts = payload.accounts.map((account) => {
    if (
      !isRecord(account) ||
      typeof account.accountId !== "string" ||
      !uuidPattern.test(account.accountId) ||
      typeof account.maskedAccountNumber !== "string" ||
      typeof account.accountType !== "string" ||
      typeof account.currency !== "string" ||
      typeof account.status !== "string" ||
      !["ACTIVE", "BLOCKED", "CLOSED"].includes(account.status)
    ) return null;
    return {
      accountId: account.accountId,
      maskedAccountNumber: account.maskedAccountNumber,
      accountType: account.accountType,
      currency: account.currency,
      status: account.status,
    };
  });
  return accounts.every(Boolean) ? accounts : null;
}

export function parsePostedBalance(payload, expectedAccountId, expectedCurrency) {
  if (
    !isRecord(payload) ||
    payload.accountId !== expectedAccountId ||
    typeof payload.currency !== "string" ||
    payload.currency !== expectedCurrency ||
    typeof payload.postedBalance !== "string" ||
    !amountPattern.test(payload.postedBalance) ||
    typeof payload.asOf !== "string" ||
    Number.isNaN(Date.parse(payload.asOf))
  ) return null;
  return {
    accountId: expectedAccountId,
    currency: payload.currency,
    postedBalance: payload.postedBalance,
    asOf: payload.asOf,
  };
}

export function formatVnd(amount) {
  if (!amountPattern.test(amount)) throw new TypeError("Invalid decimal amount.");
  const [whole, fraction = ""] = amount.split(".");
  return `${BigInt(whole).toLocaleString("vi-VN")},${fraction.padEnd(2, "0")} VND`;
}

export function parseRetailTransfer(payload) {
  const value = isRecord(payload) && isRecord(payload.transfer) ? payload.transfer : payload;
  if (
    !isRecord(value) ||
    typeof value.transferId !== "string" ||
    !uuidPattern.test(value.transferId) ||
    typeof value.transactionId !== "string" ||
    !uuidPattern.test(value.transactionId) ||
    value.operationType !== "INTERNAL" ||
    typeof value.sourceAccountId !== "string" ||
    !uuidPattern.test(value.sourceAccountId) ||
    typeof value.destinationAccountId !== "string" ||
    !uuidPattern.test(value.destinationAccountId) ||
    typeof value.processingBranchId !== "string" ||
    !uuidPattern.test(value.processingBranchId) ||
    !(typeof value.amount === "string" || typeof value.amount === "number") ||
    !amountPattern.test(String(value.amount)) ||
    value.currency !== "VND" ||
    typeof value.status !== "string" ||
    !statuses.has(value.status) ||
    !(value.ledgerJournalId === null ||
      (typeof value.ledgerJournalId === "string" && uuidPattern.test(value.ledgerJournalId))) ||
    typeof value.correlationId !== "string"
  ) return null;

  return {
    transferId: value.transferId,
    transactionId: value.transactionId,
    operationType: value.operationType,
    sourceAccountId: value.sourceAccountId,
    destinationAccountId: value.destinationAccountId,
    processingBranchId: value.processingBranchId,
    amount: String(value.amount),
    currency: value.currency,
    status: value.status,
    ledgerJournalId: value.ledgerJournalId,
    correlationId: value.correlationId,
  };
}

export function parseNotification(payload) {
  if (!isRecord(payload)) return null;
  const validReadAt = payload.readAt === null ||
    (typeof payload.readAt === "string" && !Number.isNaN(Date.parse(payload.readAt)));
  if (
    typeof payload.notificationId !== "string" ||
    !uuidPattern.test(payload.notificationId) ||
    payload.templateCode !== "TRANSFER_FAILED" ||
    payload.resourceType !== "TRANSFER" ||
    typeof payload.resourceId !== "string" ||
    !uuidPattern.test(payload.resourceId) ||
    typeof payload.failureCode !== "string" ||
    typeof payload.createdAt !== "string" ||
    Number.isNaN(Date.parse(payload.createdAt)) ||
    !validReadAt
  ) return null;
  return {
    notificationId: payload.notificationId,
    templateCode: payload.templateCode,
    resourceType: payload.resourceType,
    resourceId: payload.resourceId,
    failureCode: payload.failureCode,
    correlationId: typeof payload.correlationId === "string" ? payload.correlationId : "",
    createdAt: payload.createdAt,
    readAt: payload.readAt,
  };
}

export function parseNotifications(payload) {
  if (!Array.isArray(payload)) return null;
  const notifications = payload.map(parseNotification);
  return notifications.every(Boolean) ? notifications : null;
}

export function countUnread(notifications) {
  return notifications.filter((item) => item.readAt === null).length;
}
