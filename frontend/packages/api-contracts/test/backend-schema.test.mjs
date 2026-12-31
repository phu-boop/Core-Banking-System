import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, resolve } from "node:path";
import {
  parseAccounts,
  parseNotification,
  parsePostedBalance,
  parseRetailTransfer,
} from "../src/index.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const repositoryRoot = resolve(here, "../../../..");
const descriptor = JSON.parse(
  readFileSync(resolve(here, "../contracts/bff-api-contracts.json"), "utf8"),
);

const uuid = "11111111-1111-4111-8111-111111111111";
const otherUuid = "22222222-2222-4222-8222-222222222222";
const thirdUuid = "33333333-3333-4333-8333-333333333333";
const fourthUuid = "44444444-4444-4444-8444-444444444444";

const samples = {
  accounts: () => ({
    accounts: [{
      accountId: uuid,
      maskedAccountNumber: "****1234",
      accountType: "SAVINGS",
      currency: "VND",
      status: "ACTIVE",
    }],
  }),
  balance: () => ({
    accountId: uuid,
    currency: "VND",
    postedBalance: "100.00",
    asOf: "2026-01-01T00:00:00Z",
  }),
  "retail-transfer": () => ({
    transfer: {
      transferId: uuid,
      transactionId: otherUuid,
      operationType: "INTERNAL",
      sourceAccountId: thirdUuid,
      destinationAccountId: fourthUuid,
      processingBranchId: uuid,
      amount: "100.00",
      currency: "VND",
      status: "ACCEPTED",
      ledgerJournalId: null,
      correlationId: "corr-1",
    },
  }),
  notifications: () => ({
    notificationId: uuid,
    templateCode: "TRANSFER_FAILED",
    resourceType: "TRANSFER",
    resourceId: otherUuid,
    failureCode: "INSUFFICIENT_FUNDS",
    correlationId: "corr-1",
    createdAt: "2026-01-01T00:00:00Z",
    readAt: null,
  }),
};

const parsers = {
  parseAccounts: (payload) => parseAccounts(payload),
  parsePostedBalance: (payload) => parsePostedBalance(payload, uuid, "VND"),
  parseRetailTransfer: (payload) => parseRetailTransfer(payload),
  parseNotification: (payload) => parseNotification(payload),
};

function javaRecordFields(sourcePath, recordName) {
  const source = readFileSync(resolve(repositoryRoot, sourcePath), "utf8");
  const match = source.match(
    new RegExp(`record\\s+${recordName}\\s*\\(([\\s\\S]*?)\\)\\s*\\{`, "m"),
  );
  assert.ok(match, `Could not locate record ${recordName} in ${sourcePath}`);
  return match[1]
    .split(",")
    .map((part) => part.trim())
    .filter(Boolean)
    .map((part) => part.split(/\s+/).at(-1))
    .map((name) => name.replace(/[),;]/g, ""));
}

test("contract descriptor covers all three frontend BFFs", () => {
  assert.deepEqual(descriptor.frontends, ["internet-banking", "admin-portal", "teller-portal"]);
  assert.equal(descriptor.contracts.length, 4);
});

for (const contract of descriptor.contracts) {
  test(`${contract.name}: backend record fields match contract descriptor`, () => {
    assert.deepEqual(
      javaRecordFields(contract.backend, contract.record),
      contract.fields,
      `Backend record ${contract.record} drifted from ${contract.name} contract`,
    );
  });

  test(`${contract.name}: frontend parser accepts sample payload`, () => {
    const parser = parsers[contract.parser];
    assert.ok(parser, `Unknown parser ${contract.parser}`);
    assert.ok(parser(samples[contract.name]()), `${contract.parser} rejected valid ${contract.name} payload`);
  });

  test(`${contract.name}: frontend parser rejects payload missing any contract field`, () => {
    const parser = parsers[contract.parser];
    const sample = samples[contract.name]();
    const target = sample.accounts ? sample.accounts[0] : sample.transfer ?? sample;
    const optional = new Set(contract.notRequiredByFrontend ?? []);
    for (const field of contract.fields.filter((name) => !optional.has(name))) {
      const mutated = structuredClone(sample);
      const mutatedTarget = mutated.accounts ? mutated.accounts[0] : mutated.transfer ?? mutated;
      delete mutatedTarget[field];
      assert.equal(
        parser(mutated),
        null,
        `${contract.parser} silently accepted ${contract.name} without required field ${field}`,
      );
    }
    assert.ok(target);
  });
}

test("contract descriptor declares OpenAPI endpoint metadata for every contract", () => {
  const endpoints = new Set();
  for (const contract of descriptor.contracts) {
    const openapi = contract.openapi;
    assert.ok(openapi, `Missing OpenAPI metadata for ${contract.name}`);
    assert.ok(openapi.service, `Missing service for ${contract.name}`);
    assert.ok(openapi.path.startsWith("/v1/"), `Unexpected path for ${contract.name}`);
    assert.ok(["get", "post", "put", "patch", "delete"].includes(openapi.method));
    assert.equal(openapi.status, "200");
    assert.ok(openapi.response.schema, `Missing response schema for ${contract.name}`);
    endpoints.add(`${openapi.service} ${openapi.method.toUpperCase()} ${openapi.path}`);
  }
  assert.equal(endpoints.size, descriptor.contracts.length);
});

test("OpenAPI required response fields match frontend parser required fields", () => {
  for (const contract of descriptor.contracts) {
    const optional = new Set(contract.notRequiredByFrontend ?? []);
    const expected = contract.fields.filter((field) => !optional.has(field));
    assert.deepEqual(
      contract.openapi.response.requiredFields,
      expected,
      `OpenAPI requiredFields drifted from frontend parser requirements for ${contract.name}`,
    );
  }
});

test("OpenAPI fieldsPath resolves each contract's response object", () => {
  const expectedPaths = {
    accounts: "accounts/items",
    balance: "",
    "retail-transfer": "",
    notifications: "items",
  };
  for (const contract of descriptor.contracts) {
    assert.equal(
      contract.openapi.response.fieldsPath ?? "",
      expectedPaths[contract.name],
      `Unexpected response schema path for ${contract.name}`,
    );
  }
});
