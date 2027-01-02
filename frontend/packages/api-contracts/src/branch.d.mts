export type BranchStatus = "ACTIVE" | "INACTIVE";

export interface Branch {
  branchId: string;
  code: string;
  name: string;
  status: BranchStatus;
  createdAt: string;
  updatedAt: string;
}

export interface BranchPage {
  items: Branch[];
  page: number;
  size: number;
  totalElements: number;
}

export interface BranchListParams {
  status?: BranchStatus;
  page: number;
  size: number;
}

export interface CreateBranchInput {
  code: string;
  name: string;
}

export interface BranchProblemSummary {
  code?: string;
  detail?: string;
  correlationId?: string;
}

export type BranchApiResult<T = unknown> =
  | { ok: true; status: number; payload: T }
  | { ok: false; status: number; error: string; problem?: BranchProblemSummary };

export function isBranchUuid(value: unknown): value is string;
export function validateCreateBranchInput(value: unknown): CreateBranchInput | null;
export function validateBranchListParams(searchParams: URLSearchParams): BranchListParams | null;
export function buildBranchListQuery(params: BranchListParams): string;
export function parseBranch(value: unknown): Branch | null;
export function parseBranchPage(value: unknown): BranchPage | null;
export function requestBranchApi(
  url: string,
  accessToken: string,
  options?: { method?: "GET" | "POST" | "PATCH"; body?: unknown; correlationId?: string; fetchImpl?: typeof fetch },
): Promise<BranchApiResult>;
export function requestBranchBff(
  path: string,
  options?: { method?: "GET" | "POST" | "PATCH"; body?: unknown; fetchImpl?: typeof fetch },
): Promise<BranchApiResult>;
export function branchStatusTone(status: BranchStatus): "success" | "neutral";
export function branchErrorMessage(code?: string, fallback?: string): string;
