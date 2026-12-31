export type AccountOpeningStatus = "PENDING_APPROVAL" | "REJECTED" | "COMPLETED" | "CANCELLED";
export type AccountOpeningDecisionType = "APPROVE" | "REJECT";

export type AccountOpeningActor = {
  userId: string;
  actor: string;
};

export type AccountOpeningDecision = {
  decision: AccountOpeningDecisionType;
  decidedBy: AccountOpeningActor;
  reason: string | null;
  decidedAt: string;
};

export type AccountOpeningRequest = {
  requestId: string;
  status: AccountOpeningStatus;
  partyId: string;
  branchId: string;
  maskedAccountNumber: string;
  accountType: "PAYMENT";
  currency: "VND";
  kycReference: string;
  customerRequestReference: string;
  note: string | null;
  accountId: string | null;
  initiator: AccountOpeningActor;
  decision: AccountOpeningDecision | null;
  createdAt: string;
  updatedAt: string;
};

export type AccountOpeningSummary = {
  requestId: string;
  status: AccountOpeningStatus;
  partyId: string;
  branchId: string;
  maskedAccountNumber: string;
  accountType: "PAYMENT";
  currency: "VND";
  kycReference: string;
  customerRequestReference: string;
  accountId: string | null;
  createdAt: string;
  updatedAt: string;
};

export type AccountOpeningList = {
  items: AccountOpeningSummary[];
  page: number;
  size: number;
  total: number;
};

export type AccountOpeningProblem = {
  code?: string;
  detail?: string;
  correlationId?: string;
  retryable?: boolean;
};

export type AccountOpeningApiResult =
  | { ok: true; status: number; payload: unknown }
  | { ok: false; status: number; error: string; problem?: AccountOpeningProblem };

export function isUuid(value: unknown): value is string;
export function validateIdempotencyKey(value: unknown): string | null;
export function validateCreateAccountOpeningInput(input: unknown): {
  partyId: string;
  accountNumber: string;
  kycReference: string;
  customerRequestReference: string;
  note?: string;
} | null;
export function validateAccountOpeningDecisionInput(input: unknown): {
  decision: AccountOpeningDecisionType;
  reason?: string;
} | null;
export function validateAccountOpeningListQuery(params: Record<string, unknown>): {
  page: number;
  size: number;
  status: AccountOpeningStatus | null;
} | null;
export function parseAccountOpeningResponse(payload: unknown): AccountOpeningRequest | null;
export function parseAccountOpeningSummary(payload: unknown): AccountOpeningSummary | null;
export function parseAccountOpeningListResponse(payload: unknown): AccountOpeningList | null;
export function accountOpeningStatusLabel(status: string): string;
export function accountOpeningStatusTone(status: string): "success" | "warning" | "danger" | "neutral";
export function accountOpeningErrorMessage(code: string | undefined, fallbackError: string): string;
export function requestAccountOpeningApi(
  url: string,
  accessToken: string,
  options?: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
    correlationId?: string;
  },
  fetchImpl?: typeof fetch,
): Promise<AccountOpeningApiResult>;
export function requestAccountOpeningBff(
  url: string,
  options?: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
  },
  fetchImpl?: typeof fetch,
): Promise<AccountOpeningApiResult>;
