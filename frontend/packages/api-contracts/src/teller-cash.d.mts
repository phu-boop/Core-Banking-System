export type CashTransactionType = "DEPOSIT" | "WITHDRAWAL";
export type CashTransactionStatus = "PENDING_APPROVAL" | "REJECTED" | "PROCESSING" | "UNKNOWN" | "POSTED" | "FAILED";

export interface CreateCashInput {
  accountId: string;
  amount: string;
  currency: "VND";
  referenceNote?: string;
}

export interface CashTransactionRecord {
  transactionId: string;
  operationKey: string;
  branchId: string;
  drawerId: string | null;
  accountId: string;
  maskedAccountNumber: string;
  type: CashTransactionType;
  amount: string;
  currency: "VND";
  status: CashTransactionStatus;
  makerUserId: string | null;
  checkerUserId: string | null;
  ledgerJournalId: string | null;
  referenceNote: string | null;
  rejectionReason: string | null;
  correlationId: string;
  createdAt: string;
  updatedAt: string;
  postedAt: string | null;
  receiptId: string | null;
}

export interface CashPage {
  items: CashTransactionRecord[];
  page: number;
  size: number;
  totalElements: number;
}

export interface CashReceiptRecord {
  receiptId: string;
  receiptNumber: string;
  transactionId: string;
  branchId: string;
  reprintCount: number;
  snapshotJson: string;
  issuedAt: string;
  copy: boolean;
}

export interface CashProblemSummary {
  code?: string;
  detail?: string;
  correlationId?: string;
}

export type CashApiResult<T = unknown> =
  | { ok: true; status: number; payload: T }
  | { ok: false; status: number; error: string; problem?: CashProblemSummary };

export function isCashUuid(value: unknown): value is string;
export function validateCashIdempotencyKey(value: unknown): string | null;
export function validateCreateCashInput(value: unknown): CreateCashInput | null;
export function validateCashDecisionInput(value: unknown): { decision: "APPROVE" | "REJECT"; reason?: string } | null;
export function parseCashTransaction(value: unknown): CashTransactionRecord | null;
export function parseCashPage(value: unknown): CashPage | null;
export function parseCashReceipt(value: unknown): CashReceiptRecord | null;
export function requestCashApi(
  url: string,
  accessToken: string,
  options?: { method?: "GET" | "POST"; body?: unknown; idempotencyKey?: string; correlationId?: string; fetchImpl?: typeof fetch },
): Promise<CashApiResult>;
export function requestCashBff(
  path: string,
  options?: { method?: "GET" | "POST"; body?: unknown; idempotencyKey?: string; fetchImpl?: typeof fetch },
): Promise<CashApiResult>;
export function cashStatusLabel(status: string): string;
export function cashStatusTone(status: string): "success" | "warning" | "danger" | "neutral";
export function cashErrorMessage(code?: string, fallback?: string, detail?: string): string;
