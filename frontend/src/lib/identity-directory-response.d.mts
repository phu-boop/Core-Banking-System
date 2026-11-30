export type IdentityDirectoryAssignment = {
  roleCode: string;
  displayName: string;
  roleVersion: number;
  scopeType: "SELF" | "ORGANIZATION" | "BRANCH";
  scopeId: string;
  status: "ACTIVE" | "REVOKED";
  validFrom: string;
  expiresAt: string | null;
};

export type IdentityDirectoryUser = {
  userId: string;
  status: "ACTIVE" | "DISABLED";
  partyId: string | null;
  assignments: IdentityDirectoryAssignment[];
};

export type IdentityDirectory = {
  users: IdentityDirectoryUser[];
  total: number;
  offset: number;
  limit: number;
};

export function parseIdentityDirectory(value: unknown): IdentityDirectory | null;
