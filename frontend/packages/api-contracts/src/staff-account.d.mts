export type StaffAccountStatus = "ACTIVE" | "BLOCKED" | "CLOSED";

export type StaffAccountQuery = {
  partyId?: string;
  status?: StaffAccountStatus;
  q?: string;
  page: number;
  size: number;
};

export type StaffAccountSummary = {
  accountId: string;
  maskedAccountNumber: string;
  partyId: string;
  accountType: string;
  status: StaffAccountStatus;
  currency: string;
  branchId: string | null;
  createdAt: string;
  updatedAt: string;
};

export type StaffAccountList = {
  branchId: string;
  items: StaffAccountSummary[];
  page: number;
  size: number;
  total: number;
};

export const STAFF_ACCOUNT_STATUSES: readonly StaffAccountStatus[];
export function validateStaffAccountQuery(
  query: Record<string, unknown> | undefined | null,
): StaffAccountQuery | null;
export function parseStaffAccountSummary(value: unknown): StaffAccountSummary | null;
export function parseStaffAccountList(value: unknown): StaffAccountList | null;
export function staffAccountStatusLabel(status: string): string;
export function staffAccountStatusTone(
  status: string,
): "neutral" | "success" | "warning" | "danger";
export function staffAccountErrorMessage(status: number, error?: string): string;
