export type PartyType = "INDIVIDUAL" | "ORGANIZATION";
export type PartyStatus = "ACTIVE" | "INACTIVE";

export type PartySummary = {
  partyId: string;
  partyType: PartyType;
  status: PartyStatus;
  displayName: string;
  managingBranchId: string;
  createdAt: string;
};

export type PartyLookupResponse = {
  branchId: string;
  items: PartySummary[];
  total: number;
};

export type PartyLookupQuery = {
  q?: string;
  partyType?: PartyType;
  status?: PartyStatus;
  limit: number;
};

export type PartyLookupProblem = {
  code?: string;
  detail?: string;
  correlationId?: string;
};

export type PartyLookupResult =
  | { ok: true; status: number; payload: unknown }
  | { ok: false; status: number; error: string; problem?: PartyLookupProblem };

export function validatePartyLookupQuery(query: unknown): PartyLookupQuery | null;
export function parsePartySummary(value: unknown): PartySummary | null;
export function parsePartyLookupResponse(value: unknown): PartyLookupResponse | null;
export function requestPartyLookupApi(
  url: string,
  accessToken: string,
  options?: { correlationId?: string; fetchImpl?: typeof fetch },
): Promise<PartyLookupResult>;
export function requestPartyLookupBff(
  path: string,
  fetchImpl?: typeof fetch,
): Promise<PartyLookupResult>;
export function partyLookupErrorMessage(error: string): string;
