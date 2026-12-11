export type AccountSummary = {
  accountId: string;
  maskedAccountNumber: string;
  accountType: string;
  currency: string;
  status: "ACTIVE" | "BLOCKED" | "CLOSED";
};

export type AccountLookup =
  | { status: "authenticated"; accounts: AccountSummary[] }
  | { status: "unauthorized" }
  | { status: "forbidden" }
  | { status: "configuration-missing" }
  | { status: "unavailable" }
  | { status: "invalid-response" };

export function parseAccountList(value: unknown): AccountSummary[] | null;

export function requestAccountList(
  url: string,
  accessToken: string,
  request?: typeof fetch,
): Promise<Exclude<AccountLookup, { status: "configuration-missing" }>>;

export function requestAccountProxy(
  request?: typeof fetch,
): Promise<AccountLookup>;
  