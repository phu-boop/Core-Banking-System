export type ReportType = "ACCOUNT" | "TRANSACTION" | "AUDIT" | "OPERATIONAL";
export type ExportFormat = "CSV" | "JSON";

export interface ReportQueryParams {
  organizationId?: string;
  accountId?: string;
  branchId?: string;
  channel?: string;
  from: string;
  to: string;
  page: number;
  pageSize: number;
}

export interface ReportResponse {
  reportType: ReportType;
  rows: Record<string, unknown>[];
  generatedAt: string;
  sourceWatermark: string;
}

export interface ExportJobInput {
  exportKey: string;
  format: ExportFormat;
  from: string;
  to: string;
  organizationId?: string;
  accountId?: string;
  branchId?: string;
  channel?: string;
}

export interface ExportJob {
  reportJobId: string;
  exportKey: string;
  reportType: ReportType;
  format: ExportFormat;
  status: string;
  createdAt: string;
}

export interface ReportingProblemSummary {
  code?: string;
  detail?: string;
  correlationId?: string;
}

export type ReportingApiResult<T = unknown> =
  | { ok: true; status: number; payload: T }
  | { ok: false; status: number; error: string; problem?: ReportingProblemSummary };

export function normalizeReportType(value: unknown): ReportType | null;
export function validateReportQueryParams(searchParams: URLSearchParams): ReportQueryParams | null;
export function buildReportQuery(params: ReportQueryParams): string;
export function validateExportInput(value: unknown): ExportJobInput | null;
export function parseReportResponse(value: unknown): ReportResponse | null;
export function parseExportJob(value: unknown): ExportJob | null;
export function requestReportingApi(
  url: string,
  accessToken: string,
  options?: { method?: "GET" | "POST"; body?: unknown; correlationId?: string; fetchImpl?: typeof fetch },
): Promise<ReportingApiResult>;
export function requestReportingBff(
  path: string,
  options?: { method?: "GET" | "POST"; body?: unknown; fetchImpl?: typeof fetch },
): Promise<ReportingApiResult>;
export function reportingErrorMessage(error: string, detail?: string): string;
