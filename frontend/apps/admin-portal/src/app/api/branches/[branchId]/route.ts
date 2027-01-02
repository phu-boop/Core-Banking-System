import { isBranchUuid, parseBranch } from "@corebank/api-contracts/branch";
import { branchErrorResponse, callBranchService, jsonNoStore } from "@/lib/branch-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function GET(
  _request: Request,
  { params }: { params: Promise<{ branchId: string }> },
) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { branchId } = await params;
  if (!isBranchUuid(branchId)) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callBranchService(`/v1/branches/${branchId}`, token);
  if (!result.ok) return branchErrorResponse(result);

  const parsed = parseBranch(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}

export async function PATCH(
  request: Request,
  { params }: { params: Promise<{ branchId: string }> },
) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { branchId } = await params;
  if (!isBranchUuid(branchId)) return jsonNoStore({ error: "validation_failed" }, 400);

  let rawBody: unknown;
  try {
    rawBody = (await request.json()) as unknown;
  } catch (error) {
    if (error instanceof SyntaxError) return jsonNoStore({ error: "validation_failed" }, 400);
    throw error;
  }
  if (typeof rawBody !== "object" || rawBody === null || Array.isArray(rawBody)) {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }
  const body = rawBody as { name?: unknown; status?: unknown };
  const name = typeof body.name === "string" ? body.name.trim() : "";
  const status = body.status === "ACTIVE" || body.status === "INACTIVE" ? body.status : null;
  if (!name || name.length > 120 || !status) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callBranchService(`/v1/branches/${branchId}`, token, {
    method: "PATCH",
    body: { name, status },
  });
  if (!result.ok) return branchErrorResponse(result);

  const parsed = parseBranch(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}
