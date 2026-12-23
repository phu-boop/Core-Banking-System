export type AccountSummary = {
  accountId: string;
  maskedAccountNumber: string;
  accountType: string;
  currency: string;
  status: "ACTIVE" | "BLOCKED" | "CLOSED";
};

export type PostedBalance = {
  accountId: string;
  currency: string;
  postedBalance: string;
  asOf: string;
};

export type RetailTransfer = {
  transferId: string;
  transactionId: string;
  operationType: "INTERNAL";
  sourceAccountId: string;
  destinationAccountId: string;
  processingBranchId: string;
  amount: string;
  currency: "VND";
  status: "ACCEPTED" | "PROCESSING" | "SETTLED" | "FAILED";
  ledgerJournalId: string | null;
  correlationId: string;
};

export type NotificationItem = {
  notificationId: string;
  templateCode: "TRANSFER_FAILED";
  resourceType: "TRANSFER";
  resourceId: string;
  failureCode: string;
  correlationId: string;
  createdAt: string;
  readAt: string | null;
};

export function parseAccounts(payload: unknown): AccountSummary[] | null;
export function parsePostedBalance(
  payload: unknown,
  expectedAccountId: string,
  expectedCurrency: string,
): PostedBalance | null;
export function formatVnd(amount: string): string;
export function parseRetailTransfer(payload: unknown): RetailTransfer | null;
export function parseNotification(payload: unknown): NotificationItem | null;
export function parseNotifications(payload: unknown): NotificationItem[] | null;
export function countUnread(notifications: NotificationItem[]): number;
