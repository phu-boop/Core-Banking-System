import {
  parseOrganization,
  parseOrganizationList,
  validateCreateOrganizationInput,
} from "@corebank/api-contracts/corporate-org";
import {
  callCorporateService,
  corporateErrorResponse,
  jsonNoStore,
} from "@/lib/corporate-approval-api";
import { getServerAccessToken, isSameOriginMutation } from "@/lib/server-session";

export async function GET() {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const result = await callCorporateService("/v1/organizations/current", token, { method: "GET" });
  if (!result.ok) return corporateErrorResponse(result);

  const list = parseOrganizationList(result.payload);
  if (!list) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore({ items: list }, 200);
}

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
  const payload = validateCreateOrganizationInput(rawBody);
  if (!payload) return jsonNoStore({ error: "validation_failed" }, 400);

  const result = await callCorporateService("/v1/organizations", token, {
    method: "POST",
    body: payload,
  });
  if (!result.ok) return corporateErrorResponse(result);

  const org = parseOrganization(result.payload);
  if (!org) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(org, 201);
}
