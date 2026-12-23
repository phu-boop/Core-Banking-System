export const isUuid: (value: unknown) => value is string;
export const isProvisioningStatus: (value: unknown) => value is string;
export const validateCreateRequestInput: (value: unknown) => Record<string, unknown> | null;
export const validateIdempotencyKey: (value: unknown) => string | null;
export const validateListQuery: (
  query: Record<string, unknown> | undefined,
) => { status?: string; page: number; size: number } | null;
export const parseProvisioningResponse: (value: unknown) => ProvisioningRequest | null;
export const parseProvisioningListResponse: (value: unknown) => ProvisioningList | null;
export const maskUsername: (value: unknown) => string;
export const maskEmail: (value: unknown) => string;
export const sanitizeProvisioningResponse: (value: ProvisioningRequest) => ProvisioningRequest;
export const sanitizeProvisioningList: (value: ProvisioningList) => ProvisioningList;
export const validErrorCode: (value: unknown) => value is string;
export const upstreamError: (
  status: number,
  payload: unknown,
) => { ok: false; status: number; error: string; code?: string };
export const requestProvisioningApi: (
  url: string,
  accessToken: string,
  options?: { method?: string; body?: unknown; idempotencyKey?: string },
  request?: typeof fetch,
) => Promise<
  | { ok: true; status: number; payload: unknown }
  | { ok: false; status: number; error: string; code?: string }
>;

export type ProvisioningRequest = {
  requestId: string;
  requestType: "NEW_CUSTOMER" | "LINK_EXISTING_PARTY";
  status: string;
  branchId: string;
  partyId: string | null;
  keycloakUserId: string | null;
  username: string;
  email: string;
  kycReference: string;
  customerRequestReference: string;
  decision: { decision: "APPROVE" | "REJECT"; reason: string | null; decidedAt: string } | null;
  createdAt: string;
  updatedAt: string;
};

export type ProvisioningList = {
  items: ProvisioningRequest[];
  page: number;
  size: number;
  total: number;
};
