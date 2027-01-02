export type RetailHistoryStatus =
  | "ACCEPTED"
  | "PROCESSING"
  | "UNKNOWN"
  | "SETTLED"
  | "FAILED";

export type RetailHistoryQuery = {
  accountId?: string;
  status?: RetailHistoryStatus;
  from?: string;
  to?: string;
  page: number;
  size: number;
};

export type RetailHistoryItem = {
  transferId: string;
  transactionId: string;
  operationType: "INTERNAL";
  sourceAccountId: string;
  destinationAccountId: string;
  processingBranchId: string;
  amount: string;
  currency: "VND";
  status: RetailHistoryStatus;
  ledgerJournalId: string | null;
  correlationId: string;
  createdAt: string;
  updatedAt: string;
  failureCode: string | null;
};

export type RetailHistoryPage = {
  items: RetailHistoryItem[];
  page: number;
  size: number;
  total: number;
};

export const RETAIL_HISTORY_STATUSES: readonly RetailHistoryStatus[];
export function validateRetailHistoryQuery(
  query: Record<string, unknown> | undefined | null,
): RetailHistoryQuery | null;
export function parseRetailHistoryItem(value: unknown): RetailHistoryItem | null;
export function parseRetailHistoryPage(value: unknown): RetailHistoryPage | null;
export function retailHistoryStatusLabel(status: string): string;
export function retailHistoryStatusTone(
  status: string,
): "neutral" | "success" | "warning" | "danger";
