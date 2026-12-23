import test from "node:test";
import assert from "node:assert/strict";
import { isSameOriginMutation, isUuid, isValidTransferInput } from "../src/lib/request-validation.mjs";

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
