import "server-only";
import {
  requestIdentityDirectory,
  type IdentityDirectoryLookup,
} from "./identity-directory-api-core.mjs";
import { validateSecureUrl } from "./secure-url.mjs";

export type { IdentityDirectoryLookup };

export type IdentityDirectoryQuery = {
  userId?: string;
  offset: number;
  limit: number;
};

function identityDirectoryEndpoint(query: IdentityDirectoryQuery): string | null {
  const configuredBaseUrl = process.env.IDENTITY_API_BASE_URL;
  if (!configuredBaseUrl) {
    return null;
  }

  const endpoint = validateSecureUrl(
    configuredBaseUrl,
    "IDENTITY_API_BASE_URL",
    process.env.NODE_ENV === "production",
  );
  endpoint.pathname = `${endpoint.pathname.replace(/\/+$/, "")}/v1/identity/users`;
  endpoint.searchParams.set("offset", query.offset.toString());
  endpoint.searchParams.set("limit", query.limit.toString());
  if (query.userId) {
    endpoint.searchParams.set("userId", query.userId);
  }
  return endpoint.toString();
}

export function loadIdentityDirectory(
  accessToken: string,
  query: IdentityDirectoryQuery,
): Promise<IdentityDirectoryLookup> {
  const endpoint = identityDirectoryEndpoint(query);
  if (!endpoint) {
    return Promise.resolve({ status: "configuration-missing" });
  }
  return requestIdentityDirectory(endpoint, accessToken);
}
