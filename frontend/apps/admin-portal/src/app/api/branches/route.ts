import {
  buildBranchListQuery,
  parseBranch,
  parseBranchPage,
  validateBranchListParams,
  validateCreateBranchInput,
} from "@corebank/api-contracts/branch";
import { branchErrorResponse, callBranchService, jsonNoStore } from "@/lib/branch-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const { searchParams } = new URL(request.url);
  const params = validateBranchListParams(searchParams);
  if (!params) return jsonNoStore({ error: "validation_failed" }, 400);

  const query = buildBranchListQuery(params);
  const result = await callBranchService(`/v1/branches?${query}`, token);
  if (!result.ok) return branchErrorResponse(result);

  const parsed = parseBranchPage(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed);
}

export async function POST(request: Request) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return jsonNoStore({ error: "validation_failed" }, 400);
  }
  const validated = validateCreateBranchInput(body);
  if (!validated) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callBranchService("/v1/branches", token, {
    method: "POST",
    body: validated,
  });
  if (!result.ok) return branchErrorResponse(result);

  const parsed = parseBranch(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed, 201);
}
