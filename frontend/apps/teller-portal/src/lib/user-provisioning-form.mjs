export function buildCreatePayload(form) {
  const payload = {
    requestType: form.requestType,
    username: form.username,
    email: form.email,
    kycReference: form.kycReference,
    customerRequestReference: form.customerRequestReference,
  };
  if (form.note.trim()) payload.note = form.note;
  if (form.initialRoleVersionId.trim()) {
    payload.initialRoleVersionId = form.initialRoleVersionId;
  }
  if (form.requestType === "LINK_EXISTING_PARTY") {
    payload.partyId = form.partyId;
    return payload;
  }
  payload.party = {
    partyType: "INDIVIDUAL",
    displayName: form.displayName,
    individualProfile: {
      firstName: form.firstName,
      lastName: form.lastName,
      dateOfBirth: form.dateOfBirth,
      ...(form.nationalIdHash.trim() ? { nationalIdHash: form.nationalIdHash } : {}),
    },
  };
  return payload;
}

export function getOrCreateProvisioningAttempt(current, fingerprint, createKey) {
  if (current?.fingerprint === fingerprint) return current;
  return { fingerprint, key: createKey() };
}
