import type { RetailTransferRecord, TransferApiResult } from "./transfer-api-core.mjs";

export function getSafeJwtDiagnostics(token: string): {
  issuer: string | null;
  audience: string[];
  expiresAt: number | null;
} | null;
export function isAllowedTransferOrigin(origin: string | null, authUrl: string | undefined): boolean;
export function transferResultResponse(
  result: TransferApiResult,
): { status: number; body: { transfer: RetailTransferRecord } | { error: string } };
