const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const amountPattern = /^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/;
const retailStatuses = new Set(["ACCEPTED", "PROCESSING", "SETTLED", "FAILED"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isPositiveAmount(value) {
  if (typeof value !== "string" || !amountPattern.test(value)) {
    return false;
  }
  return BigInt(value.replace(".", "")) > 0n;
}

export function isValidVndAmount(value) {
  return isPositiveAmount(value);
}

function parseAmount(value) {
  if (typeof value === "string" && isPositiveAmount(value)) {
    return value;
  }
  if (typeof value === "number" && Number.isFinite(value) && value > 0) {
    const serialized = String(value);
    return amountPattern.test(serialized) ? serialized : null;
  }
  return null;
}

export function parseRetailTransferCommand(value, processingBranchId) {
  if (
    !isRecord(value) ||
    Object.keys(value).length !== 3 ||
    !Object.hasOwn(value, "sourceAccountId") ||
    !Object.hasOwn(value, "destinationAccountId") ||
    !Object.hasOwn(value, "amount") ||
    typeof value.sourceAccountId !== "string" ||
    !uuidPattern.test(value.sourceAccountId) ||
    typeof value.destinationAccountId !== "string" ||
    !uuidPattern.test(value.destinationAccountId) ||
    value.sourceAccountId === value.destinationAccountId ||
    !isPositiveAmount(value.amount) ||
    typeof processingBranchId !== "string" ||
    !uuidPattern.test(processingBranchId)
  ) {
    return null;
  }

  return {
    operationType: "INTERNAL",
    sourceAccountId: value.sourceAccountId,
    destinationAccountId: value.destinationAccountId,
    processingBranchId,
    amount: value.amount,
    currency: "VND",
  };
}

export function parseTransferRecord(value) {
  if (
    !isRecord(value) ||
    typeof value.transferId !== "string" ||
    !uuidPattern.test(value.transferId) ||
    typeof value.transactionId !== "string" ||
    !uuidPattern.test(value.transactionId) ||
    value.operationType !== "INTERNAL" ||
    typeof value.sourceAccountId !== "string" ||
    !uuidPattern.test(value.sourceAccountId) ||
    typeof value.destinationAccountId !== "string" ||
    !uuidPattern.test(value.destinationAccountId) ||
    typeof value.processingBranchId !== "string" ||
    !uuidPattern.test(value.processingBranchId) ||
    parseAmount(value.amount) === null ||
    value.currency !== "VND" ||
    typeof value.status !== "string" ||
    !retailStatuses.has(value.status) ||
    (value.ledgerJournalId !== null &&
      (typeof value.ledgerJournalId !== "string" || !uuidPattern.test(value.ledgerJournalId))) ||
    typeof value.correlationId !== "string"
  ) {
    return null;
  }

  return {
    transferId: value.transferId,
    transactionId: value.transactionId,
    operationType: value.operationType,
    sourceAccountId: value.sourceAccountId,
    destinationAccountId: value.destinationAccountId,
    processingBranchId: value.processingBranchId,
    amount: parseAmount(value.amount),
    currency: value.currency,
    status: value.status,
    ledgerJournalId: value.ledgerJournalId,
    correlationId: value.correlationId,
  };
}

function isTimeout(error) {
  return error instanceof TypeError ||
    (error instanceof DOMException && error.name === "TimeoutError");
}

async function parseResponse(response) {
  if (response.status === 401) {
    return { status: "unauthorized" };
  }
  if (response.status === 403) {
    return { status: "forbidden" };
  }
  if (response.status === 404) {
    return { status: "not-found" };
  }
  if (response.status === 409) {
    return { status: "conflict" };
  }
  if (response.status === 422) {
    return { status: "insufficient-funds" };
  }
  if (response.status === 400) {
    return { status: "validation-failed" };
  }
  if (response.status === 502) {
    return { status: "invalid-response" };
  }
  if (response.status === 503) {
    let payload;
    try {
      payload = await response.json();
    } catch (error) {
      if (error instanceof SyntaxError) {
        return { status: "invalid-response" };
      }
      throw error;
    }
    return payload?.error === "configuration_missing"
      ? { status: "configuration-missing" }
      : { status: "unavailable" };
  }
  if (!response.ok) {
    return { status: "unavailable" };
  }

  let payload;
  try {
    payload = await response.json();
  } catch (error) {
    if (error instanceof SyntaxError) {
      return { status: "invalid-response" };
    }
    throw error;
  }

  const transfer = parseTransferRecord(payload?.transfer ?? payload);
  return transfer ? { status: "ok", transfer } : { status: "invalid-response" };
}

export async function requestTransferApi(
  url,
  accessToken,
  { method, body, idempotencyKey } = {},
  request = fetch,
) {
  const headers = {
    Accept: "application/json",
    Authorization: `Bearer ${accessToken}`,
  };
  if (body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  if (idempotencyKey) {
    headers["Idempotency-Key"] = idempotencyKey;
  }

  try {
    const response = await request(url, {
      method,
      headers,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(10000),
    });
    return await parseResponse(response);
  } catch (error) {
    if (isTimeout(error)) {
      return { status: "unavailable" };
    }
    throw error;
  }
}

export async function requestTransferProxy(
  request = fetch,
  { method = "GET", transferId, body, idempotencyKey } = {},
) {
  const path = transferId
    ? `/api/transfers/internal/${encodeURIComponent(transferId)}${method === "POST" ? "/reconcile" : ""}`
    : "/api/transfers/internal";
  const headers = { Accept: "application/json" };
  if (body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  if (idempotencyKey) {
    headers["Idempotency-Key"] = idempotencyKey;
  }

  try {
    const response = await request(path, {
      method,
      headers,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      credentials: "same-origin",
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(12000),
    });
    return await parseResponse(response);
  } catch (error) {
    if (isTimeout(error)) {
      return { status: "unavailable" };
    }
    throw error;
  }
}
