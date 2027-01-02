export function isUuid(value: string): boolean;
export function isValidIdempotencyKey(value: unknown): value is string;
export function isValidOtpVerificationInput(value: unknown): boolean;
export function getOrCreateOtpResendKey(
  current: string | null,
  createKey: () => string,
): string;
export function isValidTransferInput(value: unknown): value is {
  sourceAccountId: string;
  destinationAccountId: string;
  amount: string;
};
export function isSameOriginMutation(origin: string | null, authUrl: string | undefined): boolean;
