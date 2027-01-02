export type ProvisioningFormValues = {
  requestType: "NEW_CUSTOMER" | "LINK_EXISTING_PARTY";
  username: string;
  email: string;
  kycReference: string;
  customerRequestReference: string;
  partyId: string;
  displayName: string;
  firstName: string;
  lastName: string;
  dateOfBirth: string;
  nationalIdHash: string;
  initialRoleVersionId: string;
  note: string;
};

export type ProvisioningAttempt = {
  fingerprint: string;
  key: string;
};

export function buildCreatePayload(form: ProvisioningFormValues): Record<string, unknown>;

export function getOrCreateProvisioningAttempt(
  current: ProvisioningAttempt | null,
  fingerprint: string,
  createKey: () => string,
): ProvisioningAttempt;
