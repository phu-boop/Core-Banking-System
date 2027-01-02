export type AdminCapabilitySection = {
  title: string;
  items: string[];
};

export type AdminCapability = {
  title: string;
  status: "IMPLEMENTED" | "PARTIALLY IMPLEMENTED" | "BLOCKED" | "NEEDS VERIFICATION";
  summary: string;
  reason: string;
  requiredBackendWork: string;
  sections: AdminCapabilitySection[];
};

export const adminCapabilities: Record<string, AdminCapability>;
