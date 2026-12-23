export type AccountSummary = {
  accountId: string;
  maskedAccountNumber: string;
  accountType: string;
  currency: string;
  status: "ACTIVE" | "BLOCKED" | "CLOSED";
};

export type AccountBalance = {
  accountId: string;
  currency: string;
  postedBalance: string;
  asOf: string;
};

export type AccountBalanceLookup =
  | { status: "loaded"; balance: AccountBalance }
  | { status: "unauthorized" }
  | { status: "forbidden" }
  | { status: "not-found" }
  | { status: "configuration-missing" }
  | { status: "unavailable" }
  | { status: "invalid-response" };

export type AccountLookup =
  | { status: "authenticated"; accounts: AccountSummary[] }
  | { status: "unauthorized" }
  | { status: "forbidden" }
  | { status: "configuration-missing" }
  | { status: "unavailable" }
  | { status: "invalid-response" };

export function parseAccountList(value: unknown): AccountSummary[] | null;

export function parseAccountBalance(
  value: unknown,
  expectedAccountId: string,
  expectedCurrency: string,
): AccountBalance | null;

export function formatPostedBalance(amount: string, currency: string): string;

export function requestAccountList(
  url: string,
  accessToken: string,
  request?: typeof fetch,
): Promise<Exclude<AccountLookup, { status: "configuration-missing" }>>;

export function requestAccountBalance(
  url: string,
  accessToken: string,
  expectedAccountId: string,
  expectedCurrency: string,
  request?: typeof fetch,
): Promise<AccountBalanceLookup>;

export function requestAccountProxy(
  request?: typeof fetch,
): Promise<AccountLookup>;

export function requestAccountBalanceProxy(
  accountId: string,
  currency: string,
  request?: typeof fetch,
): Promise<AccountBalanceLookup>;
  