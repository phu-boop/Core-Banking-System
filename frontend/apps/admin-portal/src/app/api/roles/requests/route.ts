import { validateIdempotencyKey } from "@corebank/api-contracts/user-provisioning";
import {
  parseRoleRequest,
  parseRoleRequestPage,
  validateRoleCommand,
} from "@corebank/api-contracts/role-management";
import {
  callIdentityProvisioner,
  errorResponse,
  jsonNoStore,
} from "@/lib/provisioning-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const url = new URL(request.url);
  const status = url.searchParams.get("status")?.trim() ?? "";
  const page = url.searchParams.get("page")?.trim() ?? "0";
  const size = url.searchParams.get("size")?.trim() ?? "20";
  const params = new URLSearchParams({ page, size });
  if (status) params.set("status", status);

  const result = await callIdentityProvisioner(
    `/internal/v1/provisioning/requests?${params.toString()}`,
    token,
    { method: "GET" },
  );
  if (!result.ok) return errorResponse(result);

  const parsed = parseRoleRequestPage(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed, 200);
}

export async function POST(request: Request) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const idempotencyKey = validateIdempotencyKey(request.headers.get("Idempotency-Key"));
  if (!idempotencyKey) return jsonNoStore({ error: "validation_failed" }, 400);

  let rawBody: unknown;
  try {
    rawBody = (await request.json()) as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) return jsonNoStore({ error: "validation_failed" }, 400);
    throw error;
  }
  const command = validateRoleCommand(rawBody);
  if (!command) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callIdentityProvisioner(
    "/internal/v1/provisioning/requests",
    token,
    { method: "POST", body: command, idempotencyKey },
  );
  if (!result.ok) return errorResponse(result);

  const parsed = parseRoleRequest(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed, 201);
}
