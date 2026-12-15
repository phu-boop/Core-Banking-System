import assert from "node:assert/strict";
import test from "node:test";
import {
  getTransferErrorPresentation,
  getTransferStatusPresentation,
  transferPayloadKey,
} from "../src/lib/transfer-presentation.mjs";

test("only backend retail terminal states are presented as completed or failed", () => {
  assert.equal(getTransferStatusPresentation("SETTLED").terminal, true);
  assert.equal(getTransferStatusPresentation("SETTLED").reconcile, false);
  assert.equal(getTransferStatusPresentation("FAILED").terminal, true);
  assert.equal(getTransferStatusPresentation("PROCESSING").terminal, false);
  assert.equal(getTransferStatusPresentation("PROCESSING").reconcile, true);
  assert.equal(getTransferStatusPresentation("ACCEPTED").terminal, false);
  assert.throws(() => getTransferStatusPresentation("INTERBANK_SETTLED"), TypeError);
});

test("unavailable submit encourages replay of the same request, never a new one", () => {
  assert.equal(getTransferErrorPresentation("unavailable").retry, true);
  assert.match(getTransferErrorPresentation("unavailable").detail, /cùng khóa idempotency/);
  assert.equal(getTransferErrorPresentation("insufficient-funds").retry, false);
});

test("reuses an idempotency key only for the identical transfer payload", () => {
  let generated = 0;
  const createKey = () => `key-${++generated}`;
  const firstPayload = {
    sourceAccountId: "source",
    destinationAccountId: "destination",
    amount: "12.00",
  };
  const first = transferPayloadKey(firstPayload, null, createKey);
  const replay = transferPayloadKey({ ...firstPayload }, first, createKey);
  const changed = transferPayloadKey({ ...firstPayload, amount: "13.00" }, first, createKey);

  assert.equal(first.key, "key-1");
  assert.equal(replay.key, first.key);
  assert.equal(changed.key, "key-2");
});
