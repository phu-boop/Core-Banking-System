import assert from "node:assert/strict";
import test from "node:test";
import { getIdentityAccessSummary } from "../src/lib/identity-access-presentation.mjs";

test("reports an active principal without a Party or grants as incomplete access setup", () => {
  const result = getIdentityAccessSummary({
    status: "authenticated",
    principal: {
      userId: "6f0f8b5a-8a5f-4dcb-ae59-fb0063f5b132",
      partyId: null,
      grants: [],
    },
  });

  assert.deepEqual(result, {
    userId: "6f0f8b5a-8a5f-4dcb-ae59-fb0063f5b132",
    partyId: null,
    partyStatus: "unlinked",
    grantStatus: "none",
    grants: [],
  });
});

test("preserves each permission and its explicit scope", () => {
  const result = getIdentityAccessSummary({
    status: "authenticated",
    principal: {
      userId: "6f0f8b5a-8a5f-4dcb-ae59-fb0063f5b132",
      partyId: "0c60f5e1-bcf5-44fd-9ac8-aec8d841f42e",
      grants: [
        {
          permission: "account:read",
          scopeType: "SELF",
          scopeId: "0c60f5e1-bcf5-44fd-9ac8-aec8d841f42e",
        },
      ],
    },
  });

  assert.equal(result.partyStatus, "linked");
  assert.equal(result.grantStatus, "available");
  assert.deepEqual(result.grants, [
    {
      permission: "account:read",
      scopeType: "SELF",
      scopeId: "0c60f5e1-bcf5-44fd-9ac8-aec8d841f42e",
    },
  ]);
});

test("does not produce access details for a principal that Identity did not authenticate", () => {
  assert.equal(getIdentityAccessSummary({ status: "forbidden" }), null);
});
