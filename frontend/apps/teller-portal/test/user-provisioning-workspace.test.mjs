import test from "node:test";
import assert from "node:assert/strict";
import {
  buildCreatePayload,
  getOrCreateProvisioningAttempt,
} from "../src/lib/user-provisioning-form.mjs";
import { validateCreateRequestInput } from "../../../packages/api-contracts/src/user-provisioning.mjs";

const baseForm = {
  requestType: "NEW_CUSTOMER",
  username: "customer-01",
  email: "customer@example.test",
  kycReference: "kyc-01",
  customerRequestReference: "request-01",
  partyId: "",
  displayName: "Nguyen Van A",
  firstName: "Van",
  lastName: "Nguyen",
  dateOfBirth: "1990-01-02",
  nationalIdHash: "",
  initialRoleVersionId: "",
  note: "",
};

test("new-customer form maps the party profile and omits blank optional fields", () => {
  const payload = buildCreatePayload(baseForm);
  assert.deepEqual(payload, {
    requestType: "NEW_CUSTOMER",
    username: "customer-01",
    email: "customer@example.test",
    kycReference: "kyc-01",
    customerRequestReference: "request-01",
    party: {
      partyType: "INDIVIDUAL",
      displayName: "Nguyen Van A",
      individualProfile: {
        firstName: "Van",
        lastName: "Nguyen",
        dateOfBirth: "1990-01-02",
      },
    },
  });
  assert.ok(validateCreateRequestInput(payload));
});

test("link-existing-party form sends the Party reference without creating a Party profile", () => {
  const payload = buildCreatePayload({
    ...baseForm,
    requestType: "LINK_EXISTING_PARTY",
    partyId: "f47ac10b-58cc-4372-a567-0e02b2c3d479",
    initialRoleVersionId: "94b4e2fc-02ed-4a33-8319-6d6a76afe7e8",
    note: "Verified at branch",
  });
  assert.deepEqual(payload, {
    requestType: "LINK_EXISTING_PARTY",
    username: "customer-01",
    email: "customer@example.test",
    kycReference: "kyc-01",
    customerRequestReference: "request-01",
    note: "Verified at branch",
    initialRoleVersionId: "94b4e2fc-02ed-4a33-8319-6d6a76afe7e8",
    partyId: "f47ac10b-58cc-4372-a567-0e02b2c3d479",
  });
  assert.ok(validateCreateRequestInput(payload));
});

test("retry keeps the idempotency key for the same payload and rotates it after edits", () => {
  const current = { fingerprint: "payload-a", key: "key-a" };
  let generatedKeys = 0;
  const createKey = () => `key-${++generatedKeys}`;

  assert.equal(
    getOrCreateProvisioningAttempt(current, "payload-a", createKey),
    current,
  );
  assert.equal(generatedKeys, 0);
  assert.deepEqual(
    getOrCreateProvisioningAttempt(current, "payload-b", createKey),
    { fingerprint: "payload-b", key: "key-1" },
  );
  assert.equal(generatedKeys, 1);
});
