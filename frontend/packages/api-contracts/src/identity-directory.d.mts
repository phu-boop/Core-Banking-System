export type IdentityUserStatus = "ACTIVE" | "DISABLED" | "LOCKED";

export type AdminUserQuery = {
  userId?: string;
  status?: IdentityUserStatus;
  offset: number;
  limit: number;
};

export type AdminUserAssignment = {
  roleCode: string;
  displayName: string;
  roleVersion: number;
  scopeType: string;
  scopeId: string;
  status: string;
  validFrom: string;
  expiresAt: string | null;
};

export type AdminUserEntry = {
  userId: string;
  status: IdentityUserStatus;
  partyId: string | null;
  assignments: AdminUserAssignment[];
};

export type AdminUserDirectory = {
  users: AdminUserEntry[];
  total: number;
  offset: number;
  limit: number;
};

export const IDENTITY_STATUSES: readonly IdentityUserStatus[];
export function isIdentityUuid(value: unknown): value is string;
export function validateAdminUserQuery(
  query: Record<string, unknown> | undefined | null,
): AdminUserQuery | null;
export function parseAdminUserDirectory(value: unknown): AdminUserDirectory | null;
export function adminUserErrorMessage(status: number, error?: string): string;
