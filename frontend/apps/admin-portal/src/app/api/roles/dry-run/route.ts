import {
  parseRolePreview,
  validateRoleCommand,
} from "@corebank/api-contracts/role-management";
import {
  callIdentityProvisioner,
  errorResponse,
  jsonNoStore,
} from "@/lib/provisioning-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function POST(request: Request) {
  if (!isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL)) {
    return jsonNoStore({ error: "forbidden" }, 403);
  }
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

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
    "/internal/v1/provisioning/dry-runs",
    token,
    { method: "POST", body: command },
  );
  if (!result.ok) return errorResponse(result);

  const parsed = parseRolePreview(result.payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed, 200);
}
