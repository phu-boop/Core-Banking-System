export type AdminCapability = {
  title: string;
  status: "PARTIALLY IMPLEMENTED" | "BLOCKED" | "NEEDS VERIFICATION";
  summary: string;
  reason: string;
  requiredBackendWork: string;
};

export const adminCapabilities: Record<string, AdminCapability>;
