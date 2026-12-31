export type ApprovalPolicyStatus = "DRAFT" | "ACTIVE" | "RETIRED" | "SUPERSEDED";
export type ApprovalRequestStatus = "PENDING" | "APPROVED" | "REJECTED";
export type ApprovalDecisionType = "APPROVE" | "REJECT";

export type ApprovalPolicyLevel = {
  stepNumber: number;
  roleCode: string;
  mandateScope: string;
};

export type ApprovalPolicy = {
  policyId: string;
  organizationId: string;
  operationType: string;
  version: number;
  status: ApprovalPolicyStatus;
  levels: ApprovalPolicyLevel[];
  createdAt: string;
  activatedAt: string | null;
};

export type ApprovalRequest = {
  approvalId: string;
  organizationId: string;
  operationType: string;
  operationReference: string;
  policyVersion: number;
  status: ApprovalRequestStatus;
  currentStep: number | null;
  submittedAt: string;
  completedAt: string | null;
};

export type ApprovalDecisionResult = {
  approvalId: string;
  status: ApprovalRequestStatus;
  currentStep: number | null;
  historyId: string;
};

export type ApprovalHistoryItem = {
  historyId: string;
  stepNumber: number;
  actor: string;
  decision: ApprovalDecisionType;
  reason: string | null;
  policyVersion: number;
  occurredAt: string;
  correlationId: string;
};

export type CorporateProblem = {
  code?: string;
  detail?: string;
  correlationId?: string;
};

export type CorporateApiResult =
  | { ok: true; status: number; payload: unknown }
  | { ok: false; status: number; error: string; problem?: CorporateProblem };

export function isUuid(value: unknown): value is string;
export function validateIdempotencyKey(value: unknown): string | null;
export function validateCreatePolicyInput(value: unknown): {
  operationType: string;
  levels: Array<{ roleCode: string; mandateScope: string }>;
} | null;
export function validateCorporateDecisionInput(value: unknown): {
  decision: ApprovalDecisionType;
  reason?: string;
} | null;
export function parseApprovalPolicy(value: unknown): ApprovalPolicy | null;
export function parseApprovalPolicyList(value: unknown): ApprovalPolicy[] | null;
export function parseApprovalRequest(value: unknown): ApprovalRequest | null;
export function parseApprovalRequestList(value: unknown): ApprovalRequest[] | null;
export function parseApprovalDecision(value: unknown): ApprovalDecisionResult | null;
export function parseApprovalHistoryItem(value: unknown): ApprovalHistoryItem | null;
export function parseApprovalHistoryList(value: unknown): ApprovalHistoryItem[] | null;
export function requestCorporateApi(
  url: string,
  accessToken: string,
  options?: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
    correlationId?: string;
    fetchImpl?: typeof fetch;
  },
): Promise<CorporateApiResult>;
export function requestCorporateBff(
  path: string,
  options?: {
    method?: "GET" | "POST";
    body?: unknown;
    idempotencyKey?: string;
    fetchImpl?: typeof fetch;
  },
): Promise<CorporateApiResult>;
export function corporateStatusLabel(status: string): string;
export function corporateStatusTone(status: string): "success" | "warning" | "danger" | "neutral";
export function corporateErrorMessage(code: string | undefined, fallback: string): string;
