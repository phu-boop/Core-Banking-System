export type CorporateOrganization = {
  organizationId: string;
  partyId: string;
  status: string;
  createdAt: string;
  updatedAt: string;
};

export type CorporateMembership = {
  membershipId: string;
  organizationId: string;
  userId: string;
  roleCode: string;
  status: string;
  createdAt: string;
  updatedAt: string;
};

export type CorporateMandate = {
  mandateId: string;
  membershipId: string;
  mandateScope: string;
  status: string;
  createdAt: string;
  updatedAt: string;
};

export function isCorporateOrgUuid(value: unknown): value is string;
export function validateCreateOrganizationInput(value: unknown): { partyId: string } | null;
export function validateCreateMembershipInput(
  value: unknown,
): { userId: string; roleCode: string } | null;
export function validateCreateMandateInput(
  value: unknown,
): { mandateScope: string } | null;
export function parseOrganization(value: unknown): CorporateOrganization | null;
export function parseOrganizationList(value: unknown): CorporateOrganization[] | null;
export function parseMembership(value: unknown): CorporateMembership | null;
export function parseMembershipList(value: unknown): CorporateMembership[] | null;
export function parseMandate(value: unknown): CorporateMandate | null;
export function parseMandateList(value: unknown): CorporateMandate[] | null;
export function corporateOrgErrorMessage(
  status: number,
  error?: string,
  detail?: string,
): string;
