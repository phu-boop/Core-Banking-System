import {
  validateCreateRequestInput,
  validateIdempotencyKey,
  validateListQuery,
} from "@corebank/api-contracts/user-provisioning";
import {
  callIdentityProvisioner,
  configuredBranchId,
  jsonNoStore,
  listResponse,
  requestResponse,
} from "@/lib/provisioning-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const branchId = configuredBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const url = new URL(request.url);
  const query = validateListQuery(Object.fromEntries(url.searchParams.entries()));
  if (!query) return jsonNoStore({ error: "validation_failed" }, 400);

  const backendQuery = new URLSearchParams({
    branchId,
    page: String(query.page),
    size: String(query.size),
  });
  if (query.status) backendQuery.set("status", query.status);

  const result = await callIdentityProvisioner(
    `/internal/v1/user-provisioning/requests?${backendQuery.toString()}`,
    token,
    { method: "GET" },
  );
  return listResponse(result, branchId);
}

export async function POST(request: Request) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const branchId = configuredBranchId();
  if (!branchId) return jsonNoStore({ error: "configuration_missing" }, 503);

  const idempotencyKey = validateIdempotencyKey(request.headers.get("Idempotency-Key"));
  if (!idempotencyKey) return jsonNoStore({ error: "validation_failed" }, 400);

  let input: unknown;
  try {
    input = await request.json() as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) {
      return jsonNoStore({ error: "validation_failed" }, 400);
    }
    throw error;
  }
  const payload = validateCreateRequestInput(input);
  if (!payload) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callIdentityProvisioner(
    "/internal/v1/user-provisioning/requests",
    token,
    {
      method: "POST",
      body: { ...payload, branchId },
      idempotencyKey,
    },
  );
  return requestResponse(result, 201);
}
