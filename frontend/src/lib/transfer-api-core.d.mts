export type RetailTransferStatus = "ACCEPTED" | "PROCESSING" | "SETTLED" | "FAILED";

export type RetailTransferRecord = {
  transferId: string;
  transactionId: string;
  operationType: "INTERNAL";
  sourceAccountId: string;
  destinationAccountId: string;
  processingBranchId: string;
  amount: string;
  currency: "VND";
  status: RetailTransferStatus;
  ledgerJournalId: string | null;
  correlationId: string;
};

export type RetailTransferCommand = {
  operationType: "INTERNAL";
  sourceAccountId: string;
  destinationAccountId: string;
  processingBranchId: string;
  amount: string;
  currency: "VND";
};

export type TransferApiResult =
  | { status: "ok"; transfer: RetailTransferRecord }
  | { status: "unauthorized" }
  | { status: "forbidden" }
  | { status: "not-found" }
  | { status: "conflict" }
  | { status: "insufficient-funds" }
  | { status: "validation-failed" }
  | { status: "configuration-missing" }
  | { status: "unavailable" }
  | { status: "invalid-response" };

export function parseRetailTransferCommand(
  value: unknown,
  processingBranchId: string,
): RetailTransferCommand | null;
export function isValidVndAmount(value: string): boolean;
export function parseTransferRecord(value: unknown): RetailTransferRecord | null;

export function requestTransferApi(
  url: string,
  accessToken: string,
  options?: {
    method?: "GET" | "POST";
    body?: RetailTransferCommand;
    idempotencyKey?: string;
  },
  request?: typeof fetch,
): Promise<TransferApiResult>;

export function requestTransferProxy(
  request?: typeof fetch,
  options?: {
    method?: "GET" | "POST";
    transferId?: string;
    body?: { sourceAccountId: string; destinationAccountId: string; amount: string };
    idempotencyKey?: string;
  },
): Promise<TransferApiResult>;
