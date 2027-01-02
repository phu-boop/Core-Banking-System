import {
  isTransferUuid,
  parseCorporateTransfer,
  validateCorporateTransferIdempotencyKey,
  validateCorporateTransferInput,
} from "@corebank/api-contracts/corporate-transfer";
import {
  callTransferService,
  corporateTransferErrorResponse,
  isSameOriginMutation,
  jsonNoStore,
} from "@/lib/corporate-transfer-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const url = new URL(request.url);
  const organizationId = url.searchParams.get("organizationId")?.trim() ?? "";
  if (!isTransferUuid(organizationId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const params = new URLSearchParams({
    organizationId,
    page: url.searchParams.get("page")?.trim() ?? "0",
    size: url.searchParams.get("size")?.trim() ?? "20",
  });
  const status = url.searchParams.get("status")?.trim();
  if (status) params.set("status", status);

  const result = await callTransferService(`/v1/transfers?${params.toString()}`, token, {
    method: "GET",
  });
  if (!result.ok) return corporateTransferErrorResponse(result);

  const raw = result.payload as { items?: unknown; page?: unknown; size?: unknown; total?: unknown };
  if (!Array.isArray(raw?.items) || typeof raw.page !== "number" || typeof raw.size !== "number" || typeof raw.total !== "number") {
    return jsonNoStore({ error: "invalid_response" }, 502);
  }
  const items = raw.items.map(parseCorporateTransfer);
  if (items.some((item) => item === null)) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore({ items, page: raw.page, size: raw.size, total: raw.total }, 200);
}

export async function POST(request: Request) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const idempotencyKey = validateCorporateTransferIdempotencyKey(
    request.headers.get("Idempotency-Key"),
  );
  if (!idempotencyKey) return jsonNoStore({ error: "validation_failed" }, 400);

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }
  const validated = validateCorporateTransferInput(body);
  if (!validated) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callTransferService("/v1/transfers", token, {
    method: "POST",
    body: validated,
    idempotencyKey,
  });
  if (!result.ok) return corporateTransferErrorResponse(result);

  const parsed = parseCorporateTransfer(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
