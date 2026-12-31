import assert from "node:assert/strict";
import test from "node:test";
import {
  parsePartyLookupResponse,
  requestPartyLookupApi,
  requestPartyLookupBff,
  validatePartyLookupQuery,
} from "../src/party-lookup.mjs";

const BRANCH_ID = "a8986a90-7d56-4e69-bf56-4819347adc49";
const PARTY_ID = "11111111-2222-4333-8444-555555555551";

test("validates lookup query strictly and rejects browser-supplied branchId", () => {
  assert.deepEqual(
    validatePartyLookupQuery({ q: "  Nguyen  ", partyType: "INDIVIDUAL", status: "ACTIVE", limit: "10" }),
    { q: "Nguyen", partyType: "INDIVIDUAL", status: "ACTIVE", limit: 10 },
  );
  assert.equal(validatePartyLookupQuery({ branchId: BRANCH_ID }), null);
  assert.equal(validatePartyLookupQuery({ limit: "99" }), null);
  assert.equal(validatePartyLookupQuery({ q: "a".repeat(101) }), null);
  assert.equal(validatePartyLookupQuery({ partyType: "INVALID" }), null);
});

test("parses minimal PII-safe lookup responses and strips unexpected fields", () => {
  const parsed = parsePartyLookupResponse({
    branchId: BRANCH_ID,
    total: 1,
    items: [
      {
        partyId: PARTY_ID,
        partyType: "INDIVIDUAL",
        status: "ACTIVE",
        displayName: "Nguyen Van A",
        managingBranchId: BRANCH_ID,
        createdAt: "2026-12-31T03:30:53.363Z",
        nationalIdHash: "must-be-stripped",
      },
    ],
  });
  assert.equal(parsed?.items.length, 1);
  assert.equal("nationalIdHash" in (parsed?.items[0] ?? {}), false);
  assert.equal(parsePartyLookupResponse({ branchId: "not-uuid", items: [], total: 0 }), null);
});

test("server helper attaches bearer token; browser helper never sends bearer auth", async () => {
  let seenAuth = null;
  const serverRes = await requestPartyLookupApi(
    `http://localhost:8081/v1/customers?branchId=${BRANCH_ID}`,
    "secret-tok",
    {
      fetchImpl: async (_url, init) => {
        seenAuth = new Headers(init.headers).get("Authorization");
        return new Response(
          JSON.stringify({ branchId: BRANCH_ID, items: [], total: 0 }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        );
      },
    },
  );
  assert.equal(serverRes.ok, true);
  assert.equal(seenAuth, "Bearer secret-tok");

  let browserAuth = null;
  const browserRes = await requestPartyLookupBff("/api/customers/lookup?q=an", async (_url, init) => {
    browserAuth = new Headers(init.headers).get("Authorization");
    return new Response(
      JSON.stringify({ error: "forbidden", problem: { code: "AUTH.FORBIDDEN" } }),
      { status: 403, headers: { "Content-Type": "application/json" } },
    );
  });
  assert.equal(browserAuth, null);
  assert.equal(browserRes.ok, false);
  assert.equal(browserRes.status, 403);
  assert.equal(browserRes.error, "forbidden");
});
