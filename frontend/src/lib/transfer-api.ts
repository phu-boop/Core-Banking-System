import "server-only";
import {
  parseRetailTransferCommand,
  requestTransferApi,
  type TransferApiResult,
  type RetailTransferCommand,
} from "./transfer-api-core.mjs";
import { validateSecureUrl } from "./secure-url.mjs";

const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

function transferBaseUrl(): URL | null {
  const configuredBaseUrl = process.env.TRANSFER_API_BASE_URL;
  if (!configuredBaseUrl) {
    return null;
  }
  return validateSecureUrl(
    configuredBaseUrl,
    "TRANSFER_API_BASE_URL",
    process.env.NODE_ENV === "production",
  );
}

function transferEndpoint(path: string): string | null {
  const baseUrl = transferBaseUrl();
  if (!baseUrl) {
    return null;
  }
  baseUrl.pathname = `${baseUrl.pathname.replace(/\/+$/, "")}${path}`;
  return baseUrl.toString();
}

function branchId(): string | null {
  const configuredBranchId = process.env.TRANSFER_PROCESSING_BRANCH_ID;
  return configuredBranchId && uuidPattern.test(configuredBranchId)
    ? configuredBranchId
    : null;
}

export async function submitRetailTransfer(
  value: unknown,
  accessToken: string,
  idempotencyKey: string,
): Promise<TransferApiResult> {
  const configuredBranchId = branchId();
  if (!configuredBranchId) {
    return { status: "configuration-missing" };
  }
  const command: RetailTransferCommand | null = parseRetailTransferCommand(
    value,
    configuredBranchId,
  );
  if (!command) {
    return { status: "validation-failed" };
  }
  const endpoint = transferEndpoint("/v1/transfers/internal");
  if (!endpoint) {
    return { status: "configuration-missing" };
  }
  return requestTransferApi(endpoint, accessToken, {
    method: "POST",
    body: command,
    idempotencyKey,
  });
}

export async function getRetailTransfer(
  transferId: string,
  accessToken: string,
): Promise<TransferApiResult> {
  if (!uuidPattern.test(transferId)) {
    return { status: "validation-failed" };
  }
  const endpoint = transferEndpoint(`/v1/transfers/internal/${transferId}`);
  if (!endpoint) {
    return { status: "configuration-missing" };
  }
  return requestTransferApi(endpoint, accessToken, { method: "GET" });
}

export async function reconcileRetailTransfer(
  transferId: string,
  accessToken: string,
): Promise<TransferApiResult> {
  if (!uuidPattern.test(transferId)) {
    return { status: "validation-failed" };
  }
  const endpoint = transferEndpoint(`/v1/transfers/internal/${transferId}/reconcile`);
  if (!endpoint) {
    return { status: "configuration-missing" };
  }
  return requestTransferApi(endpoint, accessToken, { method: "POST" });
}
