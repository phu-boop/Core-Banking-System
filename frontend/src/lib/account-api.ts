import "server-only";
import { requestAccountList, type AccountLookup } from "./account-api-core.mjs";
import { validateSecureUrl } from "./secure-url.mjs";

export type { AccountLookup, AccountSummary } from "./account-api-core.mjs";

function accountEndpoint(): string | null {
  const configuredBaseUrl = process.env.ACCOUNT_API_BASE_URL;
  if (!configuredBaseUrl) {
    return null;
  }

  const baseUrl = validateSecureUrl(
    configuredBaseUrl,
    "ACCOUNT_API_BASE_URL",
    process.env.NODE_ENV === "production",
  );
  baseUrl.pathname = `${baseUrl.pathname.replace(/\/+$/, "")}/v1/accounts`;
  return baseUrl.toString();
}

export function loadCustomerAccounts(accessToken: string): Promise<AccountLookup> {
  const endpoint = accountEndpoint();
  if (!endpoint) {
    return Promise.resolve({ status: "configuration-missing" });
  }
  return requestAccountList(endpoint, accessToken);
}
