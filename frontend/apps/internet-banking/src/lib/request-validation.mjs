const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const amountPattern = /^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/;

export function isUuid(value) {
  return uuidPattern.test(value);
}

export function isValidIdempotencyKey(value) {
  return typeof value === "string"
    && value.trim().length > 0
    && value.trim().length <= 128;
}

export function isValidOtpVerificationInput(value) {
  if (typeof value !== "object" || value === null || Array.isArray(value)) return false;
  if (Object.keys(value).length !== 1) return false;
  return typeof value.otpCode === "string" && /^\d{6}$/.test(value.otpCode);
}

export function getOrCreateOtpResendKey(current, createKey) {
  if (typeof current === "string" && current.trim().length > 0) return current;
  return createKey();
}

export function isValidTransferInput(value) {
  if (typeof value !== "object" || value === null || Array.isArray(value)) return false;
  const command = value;
  if (
    Object.keys(command).length !== 3 ||
    typeof command.sourceAccountId !== "string" ||
    !isUuid(command.sourceAccountId) ||
    typeof command.destinationAccountId !== "string" ||
    !isUuid(command.destinationAccountId) ||
    command.sourceAccountId === command.destinationAccountId ||
    typeof command.amount !== "string" ||
    !amountPattern.test(command.amount)
  ) return false;
  return BigInt(command.amount.replace(".", "")) > 0n;
}

export function isSameOriginMutation(origin, authUrl) {
  if (!origin || !authUrl) return false;
  try {
    return new URL(origin).origin === new URL(authUrl).origin;
  } catch (error) {
    if (error instanceof TypeError) return false;
    throw error;
  }
}
