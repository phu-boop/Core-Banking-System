import test from "node:test";
import assert from "node:assert/strict";
import {
  getOrCreateOtpResendKey,
  isSameOriginMutation,
  isValidIdempotencyKey,
  isValidOtpVerificationInput,
  isUuid,
  isValidTransferInput,
} from "../src/lib/request-validation.mjs";

const sourceAccountId = "11111111-1111-4111-8111-111111111111";
const destinationAccountId = "22222222-2222-4222-8222-222222222222";

test("validates internal transfer input and rejects unsafe shapes", () => {
  assert.equal(isValidTransferInput({ sourceAccountId, destinationAccountId, amount: "12.50" }), true);
  assert.equal(isValidTransferInput({ sourceAccountId, destinationAccountId, amount: "0" }), false);
  assert.equal(isValidTransferInput({ sourceAccountId, destinationAccountId, amount: "1.999" }), false);
  assert.equal(isValidTransferInput({ sourceAccountId, destinationAccountId, amount: "1", branchId: sourceAccountId }), false);
  assert.equal(isValidTransferInput({ sourceAccountId, destinationAccountId: sourceAccountId, amount: "1" }), false);
  assert.equal(isValidTransferInput(null), false);
});

test("validates UUIDs and enforces exact same-origin mutations", () => {
  assert.equal(isUuid(sourceAccountId), true);
  assert.equal(isUuid("not-a-uuid"), false);
  assert.equal(isSameOriginMutation("https://bank.example", "https://bank.example"), true);
  assert.equal(isSameOriginMutation("https://attacker.example", "https://bank.example"), false);
  assert.equal(isSameOriginMutation(null, "https://bank.example"), false);
  assert.equal(isSameOriginMutation("not a URL", "https://bank.example"), false);
});

test("OTP resend idempotency key is validated and reused until resend completes", () => {
  assert.equal(isValidIdempotencyKey("resend-key-1"), true);
  assert.equal(isValidIdempotencyKey(""), false);
  assert.equal(isValidIdempotencyKey("x".repeat(129)), false);

  let generated = 0;
  const createKey = () => `resend-key-${++generated}`;
  assert.equal(getOrCreateOtpResendKey(null, createKey), "resend-key-1");
  assert.equal(getOrCreateOtpResendKey("resend-key-1", createKey), "resend-key-1");
  assert.equal(generated, 1);
});

test("OTP verification accepts exactly one six-digit otpCode field", () => {
  assert.equal(isValidOtpVerificationInput({ otpCode: "123456" }), true);
  assert.equal(isValidOtpVerificationInput({ otpCode: "12345" }), false);
  assert.equal(isValidOtpVerificationInput({ otpCode: "abcdef" }), false);
  assert.equal(isValidOtpVerificationInput({ otpCode: "123456", extra: true }), false);
  assert.equal(isValidOtpVerificationInput(null), false);
});
