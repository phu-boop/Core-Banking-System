import assert from "node:assert/strict";
import test from "node:test";
import { requestIdentityDirectory } from "../src/lib/identity-directory-api-core.mjs";

const directory = {
  users: [
    {
      userId: "6f0f8b5a-8a5f-4dcb-ae59-fb0063f5b132",
      status: "ACTIVE",
      partyId: "2e0c4561-8c8a-41f0-bda4-1450a46e782d",
      assignments: [
        {
          roleCode: "RETAIL_CUSTOMER",
          displayName: "Retail Customer",
          roleVersion: 1,
          scopeType: "SELF",
          scopeId: "2e0c4561-8c8a-41f0-bda4-1450a46e782d",
          status: "ACTIVE",
          validFrom: "2026-11-30T00:00:00Z",
          expiresAt: null,
        },
      ],
    },
  ],
  total: 1,
  offset: 0,
  limit: 50,
};

function response(status, body) {
  return {
    status,
    ok: status >= 200 && status < 300,
    json: async () => body,
  };
}

test("sends the server-held token and accepts a valid scoped directory response", async () => {
  let requestUrl;
  let requestOptions;
  const result = await requestIdentityDirectory(
    "https://identity.example/v1/identity/users?offset=0&limit=50",
    "server-held-token",
    async (url, options) => {
      requestUrl = url;
      requestOptions = options;
      return response(200, directory);
    },
  );

  assert.equal(requestUrl, "https://identity.example/v1/identity/users?offset=0&limit=50");
  assert.equal(requestOptions.headers.Authorization, "Bearer server-held-token");
  assert.equal(requestOptions.cache, "no-store");
  assert.deepEqual(result, { status: "authenticated", directory });
});

test("distinguishes denied reads and unavailable service responses", async () => {
  const forbidden = await requestIdentityDirectory(
    "https://identity.example/v1/identity/users",
    "token",
    async () => response(403),
  );
  const unavailable = await requestIdentityDirectory(
    "https://identity.example/v1/identity/users",
    "token",
    async () => response(503),
  );

  assert.deepEqual(forbidden, { status: "forbidden" });
  assert.deepEqual(unavailable, { status: "unavailable" });
});

test("rejects malformed or oversized directory responses", async () => {
  const malformed = await requestIdentityDirectory(
    "https://identity.example/v1/identity/users",
    "token",
    async () => response(200, { ...directory, users: [{ ...directory.users[0], partyId: "bad" }] }),
  );
  const oversized = await requestIdentityDirectory(
    "https://identity.example/v1/identity/users",
    "token",
    async () => response(200, { ...directory, limit: 500 }),
  );

  assert.deepEqual(malformed, { status: "invalid-response" });
  assert.deepEqual(oversized, { status: "invalid-response" });
});
