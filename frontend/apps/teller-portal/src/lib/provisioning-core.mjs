const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const statuses = new Set([
  "PENDING_APPROVAL",
  "APPROVED",
  "PARTIAL",
  "READY_TO_ACTIVATE",
  "COMPLETED",
  "REJECTED",
  "CANCELLED",
]);
const requestTypes = new Set(["NEW_CUSTOMER", "LINK_EXISTING_PARTY"]);
const allowedCreateKeys = new Set([
  "requestType",
  "partyId",
  "username",
  "email",
  "firstName",
  "lastName",
  "party",
  "kycReference",
  "customerRequestReference",
  "initialRoleVersionId",
  "note",
]);
const allowedPartyKeys = new Set(["partyType", "displayName", "individualProfile"]);
const allowedProfileKeys = new Set(["firstName", "lastName", "dateOfBirth", "nationalIdHash"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

export function isProvisioningStatus(value) {
  return typeof value === "string" && statuses.has(value);
}

function trimmedText(value) {
  return typeof value === "string" ? value.trim() : "";
}

function optionalTrimmedText(value, maxLength, field) {
  if (value === undefined || value === null) return { ok: true, value: undefined };
  if (typeof value !== "string") return { ok: false };
  const trimmed = value.trim();
  if (!trimmed) return { ok: true, value: undefined };
  if (trimmed.length > maxLength) return { ok: false };
  return { ok: true, value: trimmed, field };
}

function isValidIsoDate(value) {
  if (typeof value !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const parsed = new Date(`${value}T00:00:00Z`);
  return !Number.isNaN(parsed.getTime()) && parsed.toISOString().slice(0, 10) === value;
}

/**
 * Validate the browser-supplied create payload.
 * branchId is never accepted from the browser; the BFF injects the configured branch.
 */
export function validateCreateRequestInput(value) {
  if (!isRecord(value)) return null;
  if (Object.keys(value).some((key) => !allowedCreateKeys.has(key))) return null;
  if (typeof value.requestType !== "string" || !requestTypes.has(value.requestType)) return null;

  const username = trimmedText(value.username);
  const email = trimmedText(value.email);
  const kycReference = trimmedText(value.kycReference);
  const customerRequestReference = trimmedText(value.customerRequestReference);
  if (!username || username.length > 255) return null;
  if (!email || email.length > 320 || !email.includes("@")) return null;
  if (!kycReference || kycReference.length > 128) return null;
  if (!customerRequestReference || customerRequestReference.length > 128) return null;

  const note = optionalTrimmedText(value.note, 500);
  if (!note.ok) return null;
  const firstName = optionalTrimmedText(value.firstName, 120);
  const lastName = optionalTrimmedText(value.lastName, 120);
  if (!firstName.ok || !lastName.ok) return null;

  const normalized = {
    requestType: value.requestType,
    username,
    email,
    kycReference,
    customerRequestReference,
    ...(firstName.value ? { firstName: firstName.value } : {}),
    ...(lastName.value ? { lastName: lastName.value } : {}),
    ...(note.value ? { note: note.value } : {}),
  };

  if (value.initialRoleVersionId !== undefined && value.initialRoleVersionId !== null
      && value.initialRoleVersionId !== "") {
    if (!isUuid(value.initialRoleVersionId)) return null;
    normalized.initialRoleVersionId = value.initialRoleVersionId;
  }

  if (value.requestType === "LINK_EXISTING_PARTY") {
    if (!isUuid(value.partyId)) return null;
    if (value.party !== undefined && value.party !== null) return null;
    normalized.partyId = value.partyId;
    return normalized;
  }

  if (value.partyId !== undefined && value.partyId !== null && value.partyId !== "") return null;
  if (!isRecord(value.party)) return null;
  if (Object.keys(value.party).some((key) => !allowedPartyKeys.has(key))) return null;
  if (value.party.partyType !== "INDIVIDUAL") return null;
  const displayName = trimmedText(value.party.displayName);
  if (!displayName || displayName.length > 200) return null;
  if (!isRecord(value.party.individualProfile)) return null;
  const profile = value.party.individualProfile;
  if (Object.keys(profile).some((key) => !allowedProfileKeys.has(key))) return null;
  const profileFirstName = trimmedText(profile.firstName);
  const profileLastName = trimmedText(profile.lastName);
  if (!profileFirstName || profileFirstName.length > 120) return null;
  if (!profileLastName || profileLastName.length > 120) return null;
  if (!isValidIsoDate(profile.dateOfBirth)) return null;
  let nationalIdHash;
  if (profile.nationalIdHash !== undefined && profile.nationalIdHash !== null
      && profile.nationalIdHash !== "") {
    if (typeof profile.nationalIdHash !== "string" || profile.nationalIdHash.trim().length < 32) {
      return null;
    }
    nationalIdHash = profile.nationalIdHash.trim();
  }
  normalized.firstName = normalized.firstName ?? profileFirstName;
  normalized.lastName = normalized.lastName ?? profileLastName;
  normalized.party = {
    partyType: "INDIVIDUAL",
    displayName,
    individualProfile: {
      firstName: profileFirstName,
      lastName: profileLastName,
      dateOfBirth: profile.dateOfBirth,
      ...(nationalIdHash ? { nationalIdHash } : {}),
    },
  };
  return normalized;
}

export function validateIdempotencyKey(value) {
  if (typeof value !== "string") return null;
  const normalized = value.trim();
  if (!normalized || normalized.length > 128) return null;
  return normalized;
}

export function validateListQuery(query) {
  const status = typeof query?.status === "string" && query.status ? query.status : undefined;
  if (status !== undefined && !statuses.has(status)) return null;
  const page = query?.page === undefined || query.page === "" ? 0 : Number(query.page);
  const size = query?.size === undefined || query.size === "" ? 20 : Number(query.size);
  if (!Number.isSafeInteger(page) || page < 0 || page > 10_000) return null;
  if (!Number.isSafeInteger(size) || size < 1 || size > 100) return null;
  return { status, page, size };
}

export function parseProvisioningResponse(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.requestId)) return null;
  if (typeof value.requestType !== "string" || !requestTypes.has(value.requestType)) return null;
  if (!isProvisioningStatus(value.status)) return null;
  if (!isUuid(value.branchId)) return null;
  if (typeof value.username !== "string" || typeof value.email !== "string") return null;
  if (typeof value.kycReference !== "string"
      || typeof value.customerRequestReference !== "string") return null;
  if (typeof value.createdAt !== "string" || Number.isNaN(Date.parse(value.createdAt))) return null;
  if (typeof value.updatedAt !== "string" || Number.isNaN(Date.parse(value.updatedAt))) return null;
  for (const key of ["partyId", "targetUserId", "keycloakUserId"]) {
    if (value[key] !== null && value[key] !== undefined && !isUuid(value[key])) return null;
  }
  let decision = null;
  if (value.decision !== null && value.decision !== undefined) {
    if (!isRecord(value.decision)) return null;
    if (value.decision.decision !== "APPROVE" && value.decision.decision !== "REJECT") return null;
    if (typeof value.decision.decidedAt !== "string"
        || Number.isNaN(Date.parse(value.decision.decidedAt))) return null;
    decision = {
      decision: value.decision.decision,
      reason: typeof value.decision.reason === "string" ? value.decision.reason : null,
      decidedAt: value.decision.decidedAt,
    };
  }
  return {
    requestId: value.requestId,
    requestType: value.requestType,
    status: value.status,
    branchId: value.branchId,
    partyId: value.partyId ?? null,
    keycloakUserId: value.keycloakUserId ?? null,
    username: value.username,
    email: value.email,
    kycReference: value.kycReference,
    customerRequestReference: value.customerRequestReference,
    decision,
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
  };
}

export function parseProvisioningListResponse(value) {
  if (!isRecord(value) || !Array.isArray(value.items)) return null;
  if (!Number.isSafeInteger(value.page) || !Number.isSafeInteger(value.size)
      || !Number.isSafeInteger(value.total) || value.page < 0 || value.size < 1 || value.total < 0) {
    return null;
  }
  const items = value.items.map(parseProvisioningResponse);
  if (items.some((item) => item === null)) return null;
  return { items, page: value.page, size: value.size, total: value.total };
}

export function maskUsername(username) {
  if (typeof username !== "string") return "";
  if (username.includes("***")) return username;
  const visible = username.length <= 2 ? 1 : 2;
  return `${username.slice(0, visible)}***`;
}

export function maskEmail(email) {
  if (typeof email !== "string") return "";
  if (email.includes("***") || !email.includes("@")) return email;
  const at = email.indexOf("@");
  if (at <= 0) return `***${email.slice(at)}`;
  return `${email.charAt(0)}***${email.slice(at)}`;
}

export function sanitizeProvisioningResponse(request) {
  return {
    ...request,
    username: maskUsername(request.username),
    email: maskEmail(request.email),
  };
}

export function sanitizeProvisioningList(response) {
  return {
    ...response,
    items: response.items.map(sanitizeProvisioningResponse),
  };
}

export function validErrorCode(value) {
  return typeof value === "string" && /^[A-Z][A-Z0-9_]{1,63}$/.test(value);
}

export function upstreamError(status, payload) {
  const code = isRecord(payload) && validErrorCode(payload.code) ? payload.code : undefined;
  if (status === 400) return { ok: false, status, error: "validation_failed", ...(code ? { code } : {}) };
  if (status === 401) return { ok: false, status, error: "unauthorized", ...(code ? { code } : {}) };
  if (status === 403) return { ok: false, status, error: "forbidden", ...(code ? { code } : {}) };
  if (status === 404) return { ok: false, status, error: "not_found", ...(code ? { code } : {}) };
  if (status === 409) return { ok: false, status, error: "conflict", ...(code ? { code } : {}) };
  if (status === 422) return { ok: false, status, error: "unprocessable", ...(code ? { code } : {}) };
  if (status === 503) return { ok: false, status, error: "unavailable", ...(code ? { code } : {}) };
  return { ok: false, status: 502, error: "invalid_response" };
}

function isTimeout(error) {
  return error instanceof TypeError
    || (error instanceof DOMException && error.name === "TimeoutError");
}

export async function requestProvisioningApi(
  url,
  accessToken,
  { method = "GET", body, idempotencyKey } = {},
  request = fetch,
) {
  const headers = {
    Accept: "application/json",
    Authorization: `Bearer ${accessToken}`,
    "X-Correlation-ID": crypto.randomUUID(),
  };
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (idempotencyKey) headers["Idempotency-Key"] = idempotencyKey;

  let response;
  try {
    response = await request(url, {
      method,
      headers,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(10_000),
    });
  } catch (error) {
    if (isTimeout(error)) {
      return { ok: false, status: 503, error: "unavailable" };
    }
    throw error;
  }

  let payload = null;
  let payloadIsJson = true;
  try {
    payload = await response.json();
  } catch (error) {
    if (!(error instanceof SyntaxError)) throw error;
    payloadIsJson = false;
  }

  if (!response.ok) {
    return upstreamError(response.status, payloadIsJson ? payload : null);
  }
  if (!payloadIsJson) {
    return { ok: false, status: 502, error: "invalid_response" };
  }
  return { ok: true, status: response.status, payload };
}
