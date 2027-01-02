export type RoleCommandAction = "ASSIGN_ROLE" | "REVOKE_ASSIGNMENT";
export type RoleScopeType = "SELF" | "ACCOUNT" | "BRANCH";

export type RoleCommand =
  | {
      action: "ASSIGN_ROLE";
      targetUserId: string;
      roleVersionId: string;
      scopeType: RoleScopeType;
      scopeId: string;
      validFrom: string;
      expiresAt?: string;
      reason: string;
      ticketReference: string;
    }
  | {
      action: "REVOKE_ASSIGNMENT";
      targetUserId: string;
      assignmentId: string;
      reason: string;
      ticketReference: string;
    };

export type RoleRequest = {
  requestId: string;
  action: string;
  status: string;
  payloadHash: string;
  targetUserId: string;
  reason: string;
  ticketReference: string;
  submittedAt: string;
  correlationId: string;
};

export type RoleRequestPage = {
  items: RoleRequest[];
  page: number;
  size: number;
  total: number;
};

export type RolePreview = {
  action: string;
  targetUserId: string;
  targetStatus: string;
  roleVersionId: string | null;
  roleCode: string | null;
  scopeType: string | null;
  scopeId: string | null;
  valid: boolean;
  payloadHash: string;
};

export type RoleAssignmentSummary = {
  assignmentId: string;
  userId: string;
  roleVersionId: string;
  roleCode: string;
  version: number;
  scopeType: string;
  scopeId: string;
  status: string;
  validFrom: string;
  expiresAt: string | null;
};

export const ROLE_ACTIONS: readonly RoleCommandAction[];
export const ROLE_SCOPES: readonly RoleScopeType[];
export const ROLE_REQUEST_STATUSES: readonly string[];
export function isRoleUuid(value: unknown): value is string;
export function validateRoleCommand(value: unknown): RoleCommand | null;
export function parseRoleRequest(value: unknown): RoleRequest | null;
export function parseRoleRequestPage(value: unknown): RoleRequestPage | null;
export function parseRolePreview(value: unknown): RolePreview | null;
export function parseRoleAssignment(value: unknown): RoleAssignmentSummary | null;
export function parseRoleAssignmentList(value: unknown): RoleAssignmentSummary[] | null;
export function roleRequestStatusTone(
  status: string,
): "neutral" | "success" | "warning" | "danger";
export function roleRequestStatusLabel(status: string): string;
export function roleManagementErrorMessage(
  status: number,
  error?: string,
  code?: string,
): string;
