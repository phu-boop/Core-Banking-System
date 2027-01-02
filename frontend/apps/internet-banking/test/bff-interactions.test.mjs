import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import test from "node:test";
import {
  accountsInteraction,
  balanceInteraction,
  callBackendCore,
  internalTransferDetailInteraction,
  internalTransferInteraction,
  internalTransferReconcileInteraction,
  notificationReadInteraction,
  notificationsInteraction,
} from "../src/lib/bff-interactions.mjs";

const handlers = {
  accountsInteraction,
  balanceInteraction,
  internalTransferInteraction,
  internalTransferDetailInteraction,
  internalTransferReconcileInteraction,
  notificationsInteraction,
  notificationReadInteraction,
};

function repoRoot() {
  let dir = path.dirname(fileURLToPath(import.meta.url));
  while (dir !== path.parse(dir).root) {
    if (path.basename(dir) === "Core-Banking-System") return dir;
    dir = path.dirname(dir);
  }
  throw new Error("Unable to locate repository root for T5.2 fixtures");
}

const fixturesDir = path.join(repoRoot(), "docs/specs/testing-strategy/contracts/interactions");
const fixtureFiles = [
  "p0-internal-transfer-happy.json",
  "p0-internal-transfer-problems.json",
  "p0-accounts-balance.json",
  "p0-notifications.json",
  "p1-internal-transfer-detail.json",
  "p1-internal-transfer-reconcile.json",
  "p1-bff-backend-failures.json",
];

function loadCases() {
  return fixtureFiles.flatMap((file) => {
    const fixture = JSON.parse(readFileSync(path.join(fixturesDir, file), "utf8"));
    if (fixture.consumer !== "internet-banking-bff") {
      throw new Error(`Unexpected consumer in ${file}: ${fixture.consumer}`);
    }
    return fixture.cases.map((entry) => ({ file, fixture, entry, bff: entry.bff }));
  });
}

function makeBackend(bff) {
  const calls = [];
  const simulation = bff.simulation;
  if (simulation) {
    if (simulation.kind === "missing-url") {
      return { calls, backend: (service, requestPath, token, options) => callBackendCore({ env: {}, fetchImpl: async () => { throw new Error("fetch must not be called"); } }, service, requestPath, token, options) };
    }
    if (simulation.kind === "invalid-url") {
      return { calls, backend: (service, requestPath, token, options) => callBackendCore({ env: { [simulation.service]: simulation.envValue }, fetchImpl: async () => { throw new Error("fetch must not be called"); } }, service, requestPath, token, options) };
    }
    if (simulation.kind === "fetch-throw") {
      const env = { [simulation.service]: "https://backend.example" };
      const fetchImpl = async () => {
        if (simulation.errorKind === "DOMException") {
          throw new DOMException("The operation timed out.", simulation.errorName);
        }
        throw new TypeError("fetch failed");
      };
      return { calls, backend: (service, requestPath, token, options) => callBackendCore({ env, fetchImpl }, service, requestPath, token, options) };
    }
    throw new Error(`Unknown simulation kind: ${simulation.kind}`);
  }
  if (!bff.backendRequest) {
    return {
      calls,
      backend: async () => { throw new Error("backend must not be called"); },
    };
  }
  const env = { [bff.backendRequest.service]: "https://backend.example" };
  const fetchImpl = async (url, options) => {
    calls.push({ url, options });
    const req = bff.backendRequest;
    assert.equal(url.toString(), `https://backend.example${req.path}`);
    assert.equal(options.method, req.method);
    assert.equal(options.cache, "no-store");
    assert.equal(options.redirect, "error");
    const headers = new Headers(options.headers);
    for (const [name, value] of Object.entries(req.headers ?? {})) {
      assert.equal(headers.get(name), value, `header ${name}`);
    }
    if (req.body) {
      const body = JSON.parse(options.body);
      for (const field of req.bodyRequiredFields ?? []) {
        assert.ok(Object.hasOwn(body, field), `required request field ${field}`);
      }
      assert.deepEqual(body, req.body);
    }
    const response = bff.backendResponse;
    const rawBody = response.rawBody ?? JSON.stringify(response.body);
    return new Response(rawBody, {
      status: response.status,
      headers: { "Content-Type": response.contentType, ...(response.headers ?? {}) },
    });
  };
  return {
    calls,
    backend: (service, requestPath, token, options) =>
      callBackendCore({ env, fetchImpl }, service, requestPath, token, options),
  };
}

function runInteraction(bff, backend) {
  const handler = handlers[bff.interaction];
  assert.equal(typeof handler, "function", `unknown interaction ${bff.interaction}`);
  const deps = {
    getToken: async () => bff.input.accessToken,
    backend,
  };
  if (bff.interaction === "internalTransferInteraction") {
    deps.getBody = async () => bff.input.body;
    deps.origin = bff.input.origin;
    deps.authUrl = bff.input.authUrl;
    deps.idempotencyKey = bff.input.idempotencyKey;
    deps.branchId = bff.input.branchId;
  } else if (bff.interaction === "balanceInteraction") {
    deps.accountId = bff.input.accountId;
  } else if (bff.interaction === "internalTransferDetailInteraction") {
    deps.transferId = bff.input.transferId;
  } else if (bff.interaction === "internalTransferReconcileInteraction") {
    deps.transferId = bff.input.transferId;
    deps.origin = bff.input.origin;
    deps.authUrl = bff.input.authUrl;
  } else if (bff.interaction === "notificationsInteraction") {
    deps.rawLimit = bff.input.rawLimit;
  } else if (bff.interaction === "notificationReadInteraction") {
    deps.notificationId = bff.input.notificationId;
    deps.origin = bff.input.origin;
    deps.authUrl = bff.input.authUrl;
  }
  return handler(deps);
}

for (const { file, entry, bff } of loadCases()) {
  test(`${file} :: ${entry.name}`, async () => {
    const { backend, calls } = makeBackend(bff);
    const result = await runInteraction(bff, backend);
    assert.equal(result.status, bff.expected.status);
    assert.deepEqual(result.body, bff.expected.body);
    assert.deepEqual(result.headers, bff.expected.headers);
    assert.equal(calls.length, bff.backendRequest ? 1 : 0);
  });
}

test("internal transfer guard cases reject before backend call", async () => {
  const forbidden = await internalTransferInteraction({
    getToken: async () => { throw new Error("token must not be read before origin guard"); },
    origin: "https://attacker.example",
    authUrl: "https://bank.example",
    getBody: async () => ({}),
    idempotencyKey: "11111111-1111-4111-8111-111111111111",
    branchId: "ec15165c-841e-4e31-bd37-e9c4dd9d7af1",
    backend: async () => { throw new Error("backend must not be called"); },
  });
  assert.equal(forbidden.status, 403);
  assert.deepEqual(forbidden.body, { error: "forbidden" });

  const missingKey = await internalTransferInteraction({
    getToken: async () => "server-access-token",
    origin: "https://bank.example",
    authUrl: "https://bank.example",
    getBody: async () => ({}),
    idempotencyKey: "  ",
    branchId: "ec15165c-841e-4e31-bd37-e9c4dd9d7af1",
    backend: async () => { throw new Error("backend must not be called"); },
  });
  assert.equal(missingKey.status, 400);
  assert.deepEqual(missingKey.body, { error: "validation_failed" });

  const malformedJson = await internalTransferInteraction({
    getToken: async () => "server-access-token",
    origin: "https://bank.example",
    authUrl: "https://bank.example",
    getBody: async () => { throw new SyntaxError("Unexpected token"); },
    idempotencyKey: "11111111-1111-4111-8111-111111111111",
    branchId: "ec15165c-841e-4e31-bd37-e9c4dd9d7af1",
    backend: async () => { throw new Error("backend must not be called"); },
  });
  assert.equal(malformedJson.status, 400);
  assert.deepEqual(malformedJson.body, { error: "validation_failed" });
});

test("account and notification path guards reject before backend call", async () => {
  const invalidAccountId = await balanceInteraction({
    getToken: async () => "server-access-token",
    accountId: "not-a-uuid",
    backend: async () => { throw new Error("backend must not be called"); },
  });
  assert.equal(invalidAccountId.status, 404);
  assert.deepEqual(invalidAccountId.body, { error: "not_found" });

  const invalidNotificationId = await notificationReadInteraction({
    getToken: async () => "server-access-token",
    notificationId: "not-a-uuid",
    origin: "https://bank.example",
    authUrl: "https://bank.example",
    backend: async () => { throw new Error("backend must not be called"); },
  });
  assert.equal(invalidNotificationId.status, 404);
  assert.deepEqual(invalidNotificationId.body, { error: "not_found" });

  const crossOrigin = await notificationReadInteraction({
    getToken: async () => { throw new Error("token must not be read before origin guard"); },
    notificationId: "b2222222-2222-4222-8222-222222222222",
    origin: "https://attacker.example",
    authUrl: "https://bank.example",
    backend: async () => { throw new Error("backend must not be called"); },
  });
  assert.equal(crossOrigin.status, 403);
  assert.deepEqual(crossOrigin.body, { error: "forbidden" });
});

test("transfer detail/reconcile guards reject before backend call", async () => {
  const invalidDetailId = await internalTransferDetailInteraction({
    getToken: async () => "server-access-token",
    transferId: "not-a-uuid",
    backend: async () => { throw new Error("backend must not be called"); },
  });
  assert.equal(invalidDetailId.status, 404);
  assert.deepEqual(invalidDetailId.body, { error: "not_found" });

  const missingDetailToken = await internalTransferDetailInteraction({
    getToken: async () => null,
    transferId: "82936e5c-bf63-4df3-943a-10177e4b0621",
    backend: async () => { throw new Error("backend must not be called"); },
  });
  assert.equal(missingDetailToken.status, 401);
  assert.deepEqual(missingDetailToken.body, { error: "unauthorized" });

  const crossOriginReconcile = await internalTransferReconcileInteraction({
    getToken: async () => { throw new Error("token must not be read before origin guard"); },
    transferId: "82936e5c-bf63-4df3-943a-10177e4b0621",
    origin: "https://attacker.example",
    authUrl: "https://bank.example",
    backend: async () => { throw new Error("backend must not be called"); },
  });
  assert.equal(crossOriginReconcile.status, 403);
  assert.deepEqual(crossOriginReconcile.body, { error: "forbidden" });

  const invalidReconcileId = await internalTransferReconcileInteraction({
    getToken: async () => "server-access-token",
    transferId: "not-a-uuid",
    origin: "https://bank.example",
    authUrl: "https://bank.example",
    backend: async () => { throw new Error("backend must not be called"); },
  });
  assert.equal(invalidReconcileId.status, 404);
  assert.deepEqual(invalidReconcileId.body, { error: "not_found" });
});
