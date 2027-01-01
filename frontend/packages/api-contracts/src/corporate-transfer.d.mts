export type CorporateTransferOperationType = "CORPORATE_OUTBOUND" | "INTERBANK";

export type CorporateTransferStatus =
  | "ACCEPTED"
  | "PROCESSING"
  | "UNKNOWN"
  | "SETTLED"
  | "FAILED"
  | "PENDING_APPROVAL"
  | "APPROVED"
  | "REJECTED"
  | "EXECUTION_REQUESTED"
  | "PENDING_INTERBANK"
  | "UNRESOLVED_INTERBANK"
  | "INTERBANK_SETTLED"
  | "INTERBANK_FAILED";

export interface CorporateTransferInput {
  organizationId: string;
  operationType: CorporateTransferOperationType;
  operationReference: string;
  amount: string;
  currency: string;
}

export interface CorporateTransferRecord {
  transferId: string;
  organizationId: string;
  operationType: string;
  operationReference: string;
  amount: string;
  currency: string;
  approvalRequestId: string | null;
  approvalPolicyVersion: number | null;
  approvalStatus: string | null;
  status: CorporateTransferStatus;
  makerSubject: string;
  correlationId: string;
  createdAt: string;
  updatedAt: string;
  paymentRequestId: string | null;
  paymentStatus: string | null;
}

export interface CorporateTransferProblemSummary {
  code?: string;
  detail?: string;
  correlationId?: string;
}

export type CorporateTransferApiResult<T = unknown> =
  | { ok: true; status: number; payload: T }
  | { ok: false; status: number; error: string; problem?: CorporateTransferProblemSummary };

export function isTransferUuid(value: unknown): value is string;
export function validateCorporateTransferIdempotencyKey(value: unknown): string | null;
export function validateCorporateTransferInput(value: unknown): CorporateTransferInput | null;
export function parseCorporateTransfer(value: unknown): CorporateTransferRecord | null;
export function requestCorporateTransferApi(
  url: string,
  accessToken: string,
  options?: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
    correlationId?: string;
    fetchImpl?: typeof fetch;
  },
): Promise<CorporateTransferApiResult>;
export function requestCorporateTransferBff(
  path: string,
  options?: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
    fetchImpl?: typeof fetch;
  },
): Promise<CorporateTransferApiResult>;
export function corporateTransferStatusLabel(status: string): string;
export function corporateTransferStatusTone(status: string): "success" | "warning" | "danger" | "neutral";
export function corporateTransferErrorMessage(code?: string, fallback?: string, detail?: string): string;
