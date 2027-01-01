export interface AuditRecord {
  auditRecordId: string;
  eventId: string;
  actorId: string;
  channel: string;
  action: string;
  resourceType: string;
  resourceId: string;
  organizationId: string | null;
  branchId: string | null;
  result: string;
  correlationId: string;
  occurredAt: string;
  recordedAt: string;
}

export interface AuditSearchParams {
  actorId?: string;
  resourceType?: string;
  resourceId?: string;
  organizationId?: string;
  branchId?: string;
  limit: number;
}

export interface AuditProblemSummary {
  code?: string;
  detail?: string;
  correlationId?: string;
}

export type AuditApiResult<T = unknown> =
  | { ok: true; status: number; payload: T }
  | { ok: false; status: number; error: string; problem?: AuditProblemSummary };

export function validateAuditSearchParams(searchParams: URLSearchParams): AuditSearchParams | null;
export function buildAuditSearchQuery(params: AuditSearchParams): string;
export function parseAuditRecord(value: unknown): AuditRecord | null;
export function parseAuditRecordList(value: unknown): AuditRecord[] | null;
export function requestAuditApi(
  url: string,
  accessToken: string,
  options?: { correlationId?: string; fetchImpl?: typeof fetch },
): Promise<AuditApiResult>;
export function requestAuditBff(
  path: string,
  options?: { fetchImpl?: typeof fetch },
): Promise<AuditApiResult>;
export function auditResultTone(result: string): "success" | "warning" | "danger" | "neutral";
export function auditErrorMessage(error: string, detail?: string): string;
