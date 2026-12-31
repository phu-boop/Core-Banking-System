export type AccountLifecycleAction = "BLOCK" | "UNBLOCK" | "CLOSE";
export type AccountLifecycleStatus = "PENDING_APPROVAL" | "COMPLETED" | "REJECTED" | "CANCELLED";
export type AccountStatus = "ACTIVE" | "BLOCKED" | "CLOSED";
export type AccountLifecycleDecisionType = "APPROVE" | "REJECT";

export type AccountLifecycleRequest = {
  requestId: string;
  accountId: string;
  maskedAccountNumber: string;
  partyId: string;
  branchId: string;
  action: AccountLifecycleAction;
  fromStatus: AccountStatus;
  targetStatus: AccountStatus;
  status: AccountLifecycleStatus;
  reason: string;
  initiator: { userId: string };
  decision: {
    decision: AccountLifecycleDecisionType;
    reason: string | null;
    decidedByUserId: string;
    decidedAt: string;
  } | null;
  correlationId: string;
  createdAt: string;
  updatedAt: string;
};

export type AccountLifecycleList = {
  items: AccountLifecycleRequest[];
  page: number;
  size: number;
  total: number;
};

export type LifecycleProblem = {
  code?: string;
  detail?: string;
  correlationId?: string;
};

export type LifecycleApiResult =
  | { ok: true; status: number; payload: unknown }
  | { ok: false; status: number; error: string; problem?: LifecycleProblem };

export function isUuid(value: unknown): value is string;
export function validateIdempotencyKey(value: unknown): string | null;
export function validateCreateLifecycleInput(value: unknown): {
  accountId: string;
  action: AccountLifecycleAction;
  reason: string;
} | null;
export function validateLifecycleDecisionInput(value: unknown): {
  decision: AccountLifecycleDecisionType;
  reason?: string;
} | null;
export function validateLifecycleListQuery(query: unknown): {
  status?: AccountLifecycleStatus;
  page: number;
  size: number;
} | null;
export function parseLifecycleResponse(value: unknown): AccountLifecycleRequest | null;
export function parseLifecycleListResponse(value: unknown): AccountLifecycleList | null;
export function requestLifecycleApi(
  url: string,
  accessToken: string,
  options?: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
    correlationId?: string;
    fetchImpl?: typeof fetch;
  },
): Promise<LifecycleApiResult>;
export function requestLifecycleBff(
  path: string,
  options?: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
    fetchImpl?: typeof fetch;
  },
): Promise<LifecycleApiResult>;
export function lifecycleActionLabel(action: AccountLifecycleAction): string;
export function lifecycleStatusLabel(status: AccountLifecycleStatus): string;
export function lifecycleStatusTone(status: AccountLifecycleStatus): "success" | "warning" | "danger" | "neutral";
export function lifecycleErrorMessage(code: string | undefined, fallback: string): string;
