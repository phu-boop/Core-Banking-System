export type BackendProblem = {
  type?: string;
  code?: string;
  title?: string;
  detail?: string;
  correlationId?: string;
  traceId?: string;
  retryable?: boolean;
};

export type BackendResult =
  | { ok: true; status: number; payload: unknown }
  | { ok: false; status: number; error: string; problem?: BackendProblem };

export type BackendService = "ACCOUNT_API_BASE_URL" | "TRANSFER_API_BASE_URL" | "NOTIFICATION_API_BASE_URL";

export type BackendCall = (
  service: BackendService,
  path: string,
  accessToken: string,
  options?: { method?: "GET" | "POST"; body?: unknown; idempotencyKey?: string },
) => Promise<BackendResult>;

export type InteractionResult = {
  status: number;
  body: Record<string, unknown>;
  headers: Record<string, string>;
};

export function backendErrorBody(result: Extract<BackendResult, { ok: false }>): Record<string, unknown>;

export function callBackendCore(
  deps: { env: Record<string, string | undefined>; fetchImpl: typeof fetch },
  service: BackendService,
  path: string,
  accessToken: string,
  options?: { method?: "GET" | "POST"; body?: unknown; idempotencyKey?: string },
): Promise<BackendResult>;

export function accountsInteraction(deps: {
  getToken: () => Promise<string | null>;
  backend: BackendCall;
}): Promise<InteractionResult>;

export function balanceInteraction(deps: {
  getToken: () => Promise<string | null>;
  accountId: string;
  backend: BackendCall;
}): Promise<InteractionResult>;

export function internalTransferInteraction(deps: {
  getToken: () => Promise<string | null>;
  origin: string | null;
  authUrl: string | undefined;
  getBody: () => Promise<unknown>;
  idempotencyKey: string | null;
  branchId: string | undefined;
  backend: BackendCall;
}): Promise<InteractionResult>;

export function notificationsInteraction(deps: {
  getToken: () => Promise<string | null>;
  rawLimit: string;
  backend: BackendCall;
}): Promise<InteractionResult>;

export function notificationReadInteraction(deps: {
  getToken: () => Promise<string | null>;
  notificationId: string;
  origin: string | null;
  authUrl: string | undefined;
  backend: BackendCall;
}): Promise<InteractionResult>;

export function internalTransferDetailInteraction(deps: {
  getToken: () => Promise<string | null>;
  transferId: string;
  backend: BackendCall;
}): Promise<InteractionResult>;

export function internalTransferReconcileInteraction(deps: {
  getToken: () => Promise<string | null>;
  transferId: string;
  origin: string | null;
  authUrl: string | undefined;
  backend: BackendCall;
}): Promise<InteractionResult>;
