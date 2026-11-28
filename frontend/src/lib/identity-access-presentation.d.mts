import type { IdentityLookup } from "./identity-api-core.mjs";
import type { ScopedGrant } from "./identity-response.mjs";

export type IdentityAccessSummary = {
  userId: string;
  partyId: string | null;
  partyStatus: "linked" | "unlinked";
  grantStatus: "available" | "none";
  grants: ScopedGrant[];
};

export function getIdentityAccessSummary(
  identity: IdentityLookup,
): IdentityAccessSummary | null;
