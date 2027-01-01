export type ProvisioningStatus =
  | "PENDING_APPROVAL"
  | "PENDING_OTP_VERIFICATION"
  | "APPROVED"
  | "PARTIAL"
  | "READY_TO_ACTIVATE"
  | "COMPLETED"
  | "REJECTED"
  | "CANCELLED"
  | "EXPIRED";

export type ProvisioningRequestType =
  | "NEW_CUSTOMER"
  | "LINK_EXISTING_PARTY"
  | "SELF_REGISTRATION";

export type ProvisioningDecision = "APPROVE" | "REJECT";

export type ProvisioningRequest = {
  requestId: string;
  requestType: ProvisioningRequestType;
  status: ProvisioningStatus;
  branchId: string;
  partyId: string | null;
  keycloakUserId: string | null;
  username: string;
  email: string;
  kycReference: string;
  customerRequestReference: string;
  decision: {
    decision: ProvisioningDecision;
    reason: string | null;
    decidedAt: string;
  } | null;
  appliedAt: string | null;
  activatedAt: string | null;
  createdAt: string;
  updatedAt: string;
};

export type ProvisioningList = {
  items: ProvisioningRequest[];
  page: number;
  size: number;
  total: number;
};

export type AssignableRoleVersion = {
  roleVersionId: string;
  roleCode: string;
  displayName: string;
  category: string;
  version: number;
  status: "PUBLISHED";
};

export type AssignableRoleVersionList = {
  items: AssignableRoleVersion[];
};

export type CreateProvisioningInput = {
  requestType: ProvisioningRequestType;
  username: string;
  email: string;
  kycReference: string;
  customerRequestReference: string;
  firstName?: string;
  lastName?: string;
  note?: string;
  initialRoleVersionId?: string;
  partyId?: string;
  party?: {
    partyType: "INDIVIDUAL";
    displayName: string;
    individualProfile: {
      firstName: string;
      lastName: string;
      dateOfBirth: string;
      nationalIdHash?: string;
    };
  };
};

export type ProvDecisionInput = {
  decision: ProvisioningDecision;
  reason?: string;
};

export type ProvActivateInput = {
  activationReference: string;
  note?: string;
};

export type ProvListQuery = {
  status?: ProvisioningStatus;
  page: number;
  size: number;
};

export type ProvisioningApiError = {
  ok: false;
  status: number;
  error: string;
  code?: string;
};

export type ProvisioningApiResult =
  | { ok: true; status: number; payload: unknown }
  | ProvisioningApiError;

export type ProvisioningBffResult =
  | { ok: true; status: number; payload: unknown }
  | { ok: false; status: number; error: string; code?: string };

export function isUuid(value: unknown): value is string;
export function isProvisioningStatus(value: unknown): value is ProvisioningStatus;
export function validateCreateRequestInput(value: unknown): CreateProvisioningInput | null;
export function validateDecisionInput(value: unknown): ProvDecisionInput | null;
export function validateActivateInput(value: unknown): ProvActivateInput | null;
export function validateIdempotencyKey(value: unknown): string | null;
export function validateListQuery(
  query: Record<string, unknown> | undefined | null,
): ProvListQuery | null;
export function parseProvisioningResponse(value: unknown): ProvisioningRequest | null;
export function parseProvisioningListResponse(value: unknown): ProvisioningList | null;
export function parseRoleVersionOptions(value: unknown): AssignableRoleVersionList | null;
export function maskUsername(value: unknown): string;
export function maskEmail(value: unknown): string;
export function sanitizeProvisioningResponse(
  request: ProvisioningRequest,
): ProvisioningRequest;
export function sanitizeProvisioningList(response: ProvisioningList): ProvisioningList;
export function validErrorCode(value: unknown): value is string;
export function upstreamError(status: number, payload: unknown): ProvisioningApiError;
export function parseBffError(
  status: number,
  payload: unknown,
): { status: number; error: string; code?: string };
export function requestProvisioningApi(
  url: string,
  accessToken: string,
  options?: { method?: string; body?: unknown; idempotencyKey?: string },
  request?: typeof fetch,
): Promise<ProvisioningApiResult>;
export function requestProvisioningBff(
  path: string,
  options?: { method?: string; body?: unknown; idempotencyKey?: string },
  request?: typeof fetch,
): Promise<ProvisioningBffResult>;
export function describeProvisioningError(error: string, code?: string): string;
export function provisioningStatusTone(
  status: string,
): "neutral" | "success" | "warning" | "danger";
export function provisioningStatusLabel(status: string): string;
export function provisioningRequestTypeLabel(requestType: string): string;
