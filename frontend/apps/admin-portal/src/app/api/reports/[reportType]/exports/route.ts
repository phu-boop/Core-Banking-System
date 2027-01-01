import {
  normalizeReportType,
  parseExportJob,
  validateExportInput,
} from "@corebank/api-contracts/reporting";
import { callReportingService, jsonNoStore, reportingErrorResponse } from "@/lib/reporting-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function POST(
  request: Request,
  { params }: { params: Promise<{ reportType: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { reportType } = await params;
  const normalized = normalizeReportType(reportType);
  if (!normalized) return jsonNoStore({ error: "validation_failed" }, 400);

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }
  const validated = validateExportInput(body);
  if (!validated) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callReportingService(`/v1/reports/${normalized}/exports`, token, {
    method: "POST",
    body: validated,
  });
  if (!result.ok) return reportingErrorResponse(result);

  const parsed = parseExportJob(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
