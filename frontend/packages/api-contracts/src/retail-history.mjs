const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const amountPattern = /^-?(?:0|[1-9]\d*)(?:\.\d{1,2})?$/;
const allowedQueryKeys = new Set(["accountId", "status", "from", "to", "page", "size"]);
export const RETAIL_HISTORY_STATUSES = [
  "ACCEPTED",
  "PROCESSING",
  "UNKNOWN",
  "SETTLED",
  "FAILED",
];
const retailHistoryStatusSet = new Set(RETAIL_HISTORY_STATUSES);

function isRecord(value) {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

function isValidTimestamp(value) {
  return typeof value === "string" && value.length > 0 && !Number.isNaN(Date.parse(value));
}

export function validateRetailHistoryQuery(query) {
  if (query === undefined || query === null) return { page: 0, size: 20 };
  if (!isRecord(query)) return null;
  for (const key of Object.keys(query)) {
    if (!allowedQueryKeys.has(key)) return null;
  }

  let accountId;
  if (query.accountId !== undefined && query.accountId !== null && query.accountId !== "") {
    if (!isUuid(query.accountId)) return null;
    accountId = query.accountId;
  }

  let status;
  if (query.status !== undefined && query.status !== null && query.status !== "") {
    if (typeof query.status !== "string" || !retailHistoryStatusSet.has(query.status)) return null;
    status = query.status;
  }

  let from;
  if (query.from !== undefined && query.from !== null && query.from !== "") {
    if (!isValidTimestamp(query.from)) return null;
    from = new Date(query.from).toISOString();
  }

  let to;
  if (query.to !== undefined && query.to !== null && query.to !== "") {
    if (!isValidTimestamp(query.to)) return null;
    to = new Date(query.to).toISOString();
  }

  if (from && to && Date.parse(from) > Date.parse(to)) return null;

  const page =
    query.page === undefined || query.page === null || query.page === ""
      ? 0
      : Number(query.page);
  const size =
    query.size === undefined || query.size === null || query.size === ""
      ? 20
      : Number(query.size);
  if (!Number.isSafeInteger(page) || page < 0 || page > 10_000) return null;
  if (!Number.isSafeInteger(size) || size < 1 || size > 100) return null;

  return {
    ...(accountId ? { accountId } : {}),
    ...(status ? { status } : {}),
    ...(from ? { from } : {}),
    ...(to ? { to } : {}),
    page,
    size,
  };
}

export function parseRetailHistoryItem(value) {
  if (!isRecord(value)) return null;
  if (!isUuid(value.transferId)) return null;
  if (!isUuid(value.transactionId)) return null;
  if (value.operationType !== "INTERNAL") return null;
  if (!isUuid(value.sourceAccountId)) return null;
  if (!isUuid(value.destinationAccountId)) return null;
  if (!isUuid(value.processingBranchId)) return null;
  if (!(typeof value.amount === "string" || typeof value.amount === "number")) return null;
  const amount = String(value.amount);
  if (!amountPattern.test(amount)) return null;
  if (value.currency !== "VND") return null;
  if (typeof value.status !== "string" || !retailHistoryStatusSet.has(value.status)) return null;
  if (
    value.ledgerJournalId !== null &&
    value.ledgerJournalId !== undefined &&
    !isUuid(value.ledgerJournalId)
  ) return null;
  if (typeof value.correlationId !== "string") return null;
  if (!isValidTimestamp(value.createdAt) || !isValidTimestamp(value.updatedAt)) return null;
  if (
    value.failureCode !== null &&
    value.failureCode !== undefined &&
    typeof value.failureCode !== "string"
  ) return null;

  return {
    transferId: value.transferId,
    transactionId: value.transactionId,
    operationType: "INTERNAL",
    sourceAccountId: value.sourceAccountId,
    destinationAccountId: value.destinationAccountId,
    processingBranchId: value.processingBranchId,
    amount,
    currency: "VND",
    status: value.status,
    ledgerJournalId: value.ledgerJournalId ?? null,
    correlationId: value.correlationId,
    createdAt: value.createdAt,
    updatedAt: value.updatedAt,
    failureCode: value.failureCode ?? null,
  };
}

export function parseRetailHistoryPage(value) {
  if (!isRecord(value) || !Array.isArray(value.items)) return null;
  if (
    !Number.isSafeInteger(value.page) ||
    !Number.isSafeInteger(value.size) ||
    !Number.isSafeInteger(value.total) ||
    value.page < 0 ||
    value.size < 1 ||
    value.total < 0
  ) return null;
  const items = value.items.map(parseRetailHistoryItem);
  if (items.some((item) => item === null)) return null;
  return { items, page: value.page, size: value.size, total: value.total };
}

export function retailHistoryStatusLabel(status) {
  switch (status) {
    case "SETTLED":
      return "Đã hạch toán";
    case "FAILED":
      return "Thất bại";
    case "UNKNOWN":
      return "Chưa rõ — đang đối soát";
    case "PROCESSING":
      return "Đang xử lý";
    case "ACCEPTED":
      return "Đã tiếp nhận";
    default:
      return status;
  }
}

export function retailHistoryStatusTone(status) {
  switch (status) {
    case "SETTLED":
      return "success";
    case "FAILED":
      return "danger";
    case "UNKNOWN":
    case "PROCESSING":
    case "ACCEPTED":
      return "warning";
    default:
      return "neutral";
  }
}
