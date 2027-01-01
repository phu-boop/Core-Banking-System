import {
  buildReportQuery,
  normalizeReportType,
  parseReportResponse,
  validateReportQueryParams,
} from "@corebank/api-contracts/reporting";
import { callReportingService, jsonNoStore, reportingErrorResponse } from "@/lib/reporting-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  request: Request,
  { params }: { params: Promise<{ reportType: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { reportType } = await params;
  const normalized = normalizeReportType(reportType);
  if (!normalized) return jsonNoStore({ error: "validation_failed" }, 400);

  const { searchParams } = new URL(request.url);
  const validated = validateReportQueryParams(searchParams);
  if (!validated) return jsonNoStore({ error: "validation_failed" }, 400);

  const query = buildReportQuery(validated);
  const result = await callReportingService(`/v1/reports/${normalized}?${query}`, token);
  if (!result.ok) return reportingErrorResponse(result);

  const parsed = parseReportResponse(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
