const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const amountPattern = /^-?(?:0|[1-9]\d*)(?:\.\d{1,2})?$/;
const timestampPattern =
  /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})$/;
const accountStatuses = new Set(["ACTIVE", "BLOCKED", "CLOSED"]);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function parseAccountSummary(value) {
  if (
    !isRecord(value) ||
    typeof value.accountId !== "string" ||
    !uuidPattern.test(value.accountId) ||
    typeof value.maskedAccountNumber !== "string" ||
    !/^\*{4}[A-Za-z0-9-]{0,4}$/.test(value.maskedAccountNumber) ||
    typeof value.accountType !== "string" ||
    value.accountType.length === 0 ||
    typeof value.currency !== "string" ||
    value.currency.length === 0 ||
    typeof value.status !== "string" ||
    !accountStatuses.has(value.status)
  ) {
    return null;
  }

  return {
    accountId: value.accountId,
    maskedAccountNumber: value.maskedAccountNumber,
    accountType: value.accountType,
    currency: value.currency,
    status: value.status,
  };
}

export function parseAccountList(value) {
  if (!isRecord(value) || !Array.isArray(value.accounts)) {
    return null;
  }

  const accounts = value.accounts.map(parseAccountSummary);
  return accounts.every((account) => account !== null) ? accounts : null;
}

export function parseAccountBalance(value, expectedAccountId, expectedCurrency) {
  if (
    !isRecord(value) ||
    typeof value.accountId !== "string" ||
    !uuidPattern.test(value.accountId) ||
    value.accountId !== expectedAccountId ||
    typeof value.currency !== "string" ||
    !/^[A-Z]{3}$/.test(value.currency) ||
    value.currency !== expectedCurrency ||
    typeof value.postedBalance !== "string" ||
    !amountPattern.test(value.postedBalance) ||
    typeof value.asOf !== "string" ||
    !timestampPattern.test(value.asOf) ||
    !Number.isFinite(Date.parse(value.asOf))
  ) {
    return null;
  }

  return {
    accountId: value.accountId,
    currency: value.currency,
    postedBalance: value.postedBalance,
    asOf: value.asOf,
  };
}

export function formatPostedBalance(amount, currency) {
  if (!amountPattern.test(amount) || !/^[A-Z]{3}$/.test(currency)) {
    throw new Error("Cannot format an invalid posted balance.");
  }

  const [whole, fraction = ""] = amount.split(".");
  return `${BigInt(whole).toLocaleString("vi-VN")},${fraction.padEnd(2, "0")} ${currency}`;
}

export async function requestAccountList(url, accessToken, request = fetch) {
  let response;
  try {
    response = await request(url, {
      method: "GET",
      headers: {
        Accept: "application/json",
        Authorization: `Bearer ${accessToken}`,
      },
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(5000),
    });
  } catch (error) {
    if (
      error instanceof TypeError ||
      (error instanceof DOMException && error.name === "TimeoutError")
    ) {
      return { status: "unavailable" };
    }
    throw error;
  }

  if (response.status === 401) {
    return { status: "unauthorized" };
  }
  if (response.status === 403) {
    return { status: "forbidden" };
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

  const accounts = parseAccountList(payload);
  return accounts ? { status: "authenticated", accounts } : { status: "invalid-response" };
}

export async function requestAccountBalance(
  url,
  accessToken,
  expectedAccountId,
  expectedCurrency,
  request = fetch,
) {
  let response;
  try {
    response = await request(url, {
      method: "GET",
      headers: {
        Accept: "application/json",
        Authorization: `Bearer ${accessToken}`,
      },
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(5000),
    });
  } catch (error) {
    if (
      error instanceof TypeError ||
      (error instanceof DOMException && error.name === "TimeoutError")
    ) {
      return { status: "unavailable" };
    }
    throw error;
  }

  if (response.status === 401) {
    return { status: "unauthorized" };
  }
  if (response.status === 403) {
    return { status: "forbidden" };
  }
  if (response.status === 404) {
    return { status: "not-found" };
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

  const balance = parseAccountBalance(payload, expectedAccountId, expectedCurrency);
  return balance ? { status: "loaded", balance } : { status: "invalid-response" };
}

export async function requestAccountProxy(request = fetch) {
  let response;
  try {
    response = await request("/api/accounts", {
      method: "GET",
      headers: { Accept: "application/json" },
      credentials: "same-origin",
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(10000),
    });
  } catch (error) {
    if (
      error instanceof TypeError ||
      (error instanceof DOMException && error.name === "TimeoutError")
    ) {
      return { status: "unavailable" };
    }
    throw error;
  }

  if (response.status === 401) {
    return { status: "unauthorized" };
  }
  if (response.status === 403) {
    return { status: "forbidden" };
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

  const accounts = parseAccountList(payload);
  return accounts ? { status: "authenticated", accounts } : { status: "invalid-response" };
}

export async function requestAccountBalanceProxy(
  accountId,
  currency,
  request = fetch,
) {
  if (!uuidPattern.test(accountId)) {
    return { status: "not-found" };
  }

  let response;
  try {
    response = await request(`/api/accounts/${accountId}/balance`, {
      method: "GET",
      headers: { Accept: "application/json" },
      credentials: "same-origin",
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(10000),
    });
  } catch (error) {
    if (
      error instanceof TypeError ||
      (error instanceof DOMException && error.name === "TimeoutError")
    ) {
      return { status: "unavailable" };
    }
    throw error;
  }

  if (response.status === 401) {
    return { status: "unauthorized" };
  }
  if (response.status === 403) {
    return { status: "forbidden" };
  }
  if (response.status === 404) {
    return { status: "not-found" };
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

  const balance = parseAccountBalance(payload, accountId, currency);
  return balance ? { status: "loaded", balance } : { status: "invalid-response" };
}
