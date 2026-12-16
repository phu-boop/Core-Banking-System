import type {
  RetailTransferStatus,
} from "./transfer-api-core.mjs";

export type TransferErrorState =
  | "unauthorized"
  | "forbidden"
  | "not-found"
  | "conflict"
  | "insufficient-funds"
  | "validation-failed"
  | "configuration-missing"
  | "unavailable"
  | "invalid-response";

export function getTransferStatusPresentation(status: RetailTransferStatus): {
  title: string;
  detail: string;
  className: string;
  reconcile: boolean;
  terminal: boolean;
};
export function getTransferErrorPresentation(status: TransferErrorState): {
  title: string;
  detail: string;
  retry: boolean;
};
export function transferPayloadKey(
  payload: { sourceAccountId: string; destinationAccountId: string; amount: string },
  previous: { fingerprint: string; key: string } | null,
  createKey?: () => string,
): { fingerprint: string; key: string };
