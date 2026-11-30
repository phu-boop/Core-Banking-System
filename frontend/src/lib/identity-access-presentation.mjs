export function getIdentityAccessSummary(identity) {
  if (identity.status !== "authenticated") {
    return null;
  }

  const { principal } = identity;
  return {
    userId: principal.userId,
    partyId: principal.partyId,
    partyStatus: principal.partyId ? "linked" : "unlinked",
    grantStatus: principal.grants.length > 0 ? "available" : "none",
    grants: principal.grants.map(({ permission, scopeType, scopeId }) => ({
      permission,
      scopeType,
      scopeId,
    })),
  };
}
