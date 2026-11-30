const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const scopeTypes = new Set(["SELF", "ORGANIZATION", "BRANCH"]);
const identityStatuses = new Set(["ACTIVE", "DISABLED"]);
const assignmentStatuses = new Set(["ACTIVE", "REVOKED"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isTimestamp(value) {
  return typeof value === "string" && !Number.isNaN(Date.parse(value));
}

function isAssignment(value) {
  return (
    isRecord(value) &&
    typeof value.roleCode === "string" &&
    value.roleCode.length > 0 &&
    typeof value.displayName === "string" &&
    value.displayName.length > 0 &&
    Number.isInteger(value.roleVersion) &&
    value.roleVersion > 0 &&
    scopeTypes.has(value.scopeType) &&
    typeof value.scopeId === "string" &&
    value.scopeId.length > 0 &&
    assignmentStatuses.has(value.status) &&
    isTimestamp(value.validFrom) &&
    (value.expiresAt === null || isTimestamp(value.expiresAt))
  );
}

function isUser(value) {
  return (
    isRecord(value) &&
    typeof value.userId === "string" &&
    uuidPattern.test(value.userId) &&
    identityStatuses.has(value.status) &&
    (value.partyId === null ||
      (typeof value.partyId === "string" && uuidPattern.test(value.partyId))) &&
    Array.isArray(value.assignments) &&
    value.assignments.every(isAssignment)
  );
}

export function parseIdentityDirectory(value) {
  if (
    !isRecord(value) ||
    !Array.isArray(value.users) ||
    !value.users.every(isUser) ||
    !Number.isSafeInteger(value.total) ||
    value.total < 0 ||
    !Number.isSafeInteger(value.offset) ||
    value.offset < 0 ||
    !Number.isSafeInteger(value.limit) ||
    value.limit < 1 ||
    value.limit > 100
  ) {
    return null;
  }

  return {
    users: value.users,
    total: value.total,
    offset: value.offset,
    limit: value.limit,
  };
}
