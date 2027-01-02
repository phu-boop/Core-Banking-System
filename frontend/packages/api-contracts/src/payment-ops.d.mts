export type PaymentStatus =
  | "PENDING_SUBMISSION"
  | "UNRESOLVED"
  | "SETTLED"
  | "FAILED";

export type PaymentOutcome = "SETTLED" | "FAILED" | "UNRESOLVED";

export type PaymentOutcomeInput = {
  outcome: PaymentOutcome;
  outcomeSource: string;
  providerReference?: string;
  correlationId?: string;
};

export type PaymentRecord = {
  paymentId: string;
  transferId: string;
  amount: string;
  currency: string;
  destinationReference: string;
  status: PaymentStatus;
  providerReference: string | null;
  correlationId: string;
  createdAt: string;
  updatedAt: string;
};

export const PAYMENT_STATUSES: readonly PaymentStatus[];
export const PAYMENT_OUTCOMES: readonly PaymentOutcome[];
export function isPaymentUuid(value: unknown): value is string;
export function validatePaymentOutcomeInput(value: unknown): PaymentOutcomeInput | null;
export function parsePaymentRecord(value: unknown): PaymentRecord | null;
export function paymentStatusLabel(status: string): string;
export function paymentStatusTone(
  status: string,
): "neutral" | "success" | "warning" | "danger";
export function paymentOpsErrorMessage(
  status: number,
  error?: string,
  detail?: string,
): string;
