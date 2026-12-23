import "server-only";
import { validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { isUuid, requestProvisioningApi } from "./provisioning-core.mjs";

export type ProvisionerResult = Awaited<ReturnType<typeof requestProvisioningApi>>;

export function configuredBranchId(): string | null {
  const branchId = process.env.USER_PROVISIONING_BRANCH_ID?.trim();
  return branchId && isUuid(branchId) ? branchId : null;
}

export async function callIdentityProvisioner(
  path: string,
  accessToken: string,
  options: { method?: "GET" | "POST"; body?: unknown; idempotencyKey?: string } = {},
): Promise<ProvisionerResult> {
  const configured = process.env.IDENTITY_PROVISIONER_API_BASE_URL;
  if (!configured) {
    return { ok: false, status: 503, error: "configuration_missing" };
  }
  let endpoint: URL;
  try {
    endpoint = validateSecureUrl(
      configured,
      "IDENTITY_PROVISIONER_API_BASE_URL",
      process.env.NODE_ENV === "production",
    );
  } catch (error) {
    if (error instanceof TypeError || error instanceof Error) {
      return { ok: false, status: 503, error: "configuration_missing" };
    }
    throw error;
  }
  endpoint.pathname = `${endpoint.pathname.replace(/\/+$/, "")}${path}`;
  return requestProvisioningApi(endpoint.toString(), accessToken, options);
}
