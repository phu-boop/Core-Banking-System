import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import {
  parseAdminUserDirectory,
  validateAdminUserQuery,
} from "@corebank/api-contracts/identity-directory";
import { jsonNoStore } from "@/lib/provisioning-api";
import { getServerAccessToken } from "@/lib/server-session";

export async function GET(request: Request) {
  const token = await getServerAccessToken();
  if (!token) return jsonNoStore({ error: "unauthorized" }, 401);

  const configured = process.env.IDENTITY_SERVICE_BASE_URL;
  if (!configured) return jsonNoStore({ error: "configuration_missing" }, 503);

  let base: URL;
  try {
    base = validateSecureUrl(
      configured,
      "IDENTITY_SERVICE_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return jsonNoStore({ error: "configuration_missing" }, 503);
    }
    throw error;
  }

  const url = new URL(request.url);
  const query = validateAdminUserQuery(Object.fromEntries(url.searchParams.entries()));
  if (!query) return jsonNoStore({ error: "validation_failed" }, 400);

  const params = new URLSearchParams({
    offset: String(query.offset),
    limit: String(query.limit),
  });
  if (query.userId) params.set("userId", query.userId);
  if (query.status) params.set("status", query.status);

  const target = new URL(
    `${base.pathname.replace(/\/+$/, "")}/v1/identity/admin/users?${params.toString()}`,
    base.origin,
  );
  let response: Response;
  try {
    response = await fetch(target, {
      method: "GET",
      headers: {
        Accept: "application/json, application/problem+json",
        Authorization: `Bearer ${token}`,
        "X-Correlation-ID": crypto.randomUUID(),
      },
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(8_000),
    });
  } catch (error) {
    if (
      error instanceof TypeError ||
      (error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError"))
    ) {
      return jsonNoStore({ error: "unavailable" }, 503);
    }
    throw error;
  }

  let payload: unknown = null;
  let isJson = true;
  try {
    payload = (await response.json()) as unknown;
  } catch (error) {
    if (!(error instanceof SyntaxError)) throw error;
    isJson = false;
  }

  if (!response.ok) {
    const error = response.status === 401 ? "unauthorized"
      : response.status === 403 ? "forbidden"
        : response.status === 400 ? "validation_failed"
          : response.status === 502 ? "invalid_response"
            : "unavailable";
    return jsonNoStore({ error }, response.status);
  }
  if (!isJson) return jsonNoStore({ error: "invalid_response" }, 502);
  const parsed = parseAdminUserDirectory(payload);
  if (!parsed) return jsonNoStore({ error: "invalid_response" }, 502);
  return jsonNoStore(parsed, 200);
}
