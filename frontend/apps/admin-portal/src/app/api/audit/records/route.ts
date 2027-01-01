import {
  buildAuditSearchQuery,
  parseAuditRecordList,
  validateAuditSearchParams,
} from "@corebank/api-contracts/audit";
import { auditErrorResponse, callAuditService, jsonNoStore } from "@/lib/audit-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { searchParams } = new URL(request.url);
  const validated = validateAuditSearchParams(searchParams);
  if (!validated) return jsonNoStore({ error: "validation_failed" }, 400);

  const query = buildAuditSearchQuery(validated);
  const result = await callAuditService(`/v1/audit/records?${query}`, token);
  if (!result.ok) return auditErrorResponse(result);

  const parsed = parseAuditRecordList(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
