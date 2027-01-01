import {
  isTransferUuid,
  parseCorporateTransfer,
} from "@corebank/api-contracts/corporate-transfer";
import {
  callTransferService,
  corporateTransferErrorResponse,
  jsonNoStore,
} from "@/lib/corporate-transfer-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ transferId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { transferId } = await params;
  if (!isTransferUuid(transferId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callTransferService(`/v1/transfers/${transferId}`, token);
  if (!result.ok) return corporateTransferErrorResponse(result);

  const parsed = parseCorporateTransfer(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
