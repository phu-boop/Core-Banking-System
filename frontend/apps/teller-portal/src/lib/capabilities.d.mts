export type TellerCapabilitySection = {
  title: string;
  items: string[];
};

export type TellerCapability = {
  title: string;
  status: "IMPLEMENTED" | "NOT IMPLEMENTED" | "PARTIALLY IMPLEMENTED" | "NEEDS VERIFICATION";
  summary: string;
  reason: string;
  requiredBackendWork: string;
  sections: TellerCapabilitySection[];
};

export const tellerCapabilities: Record<string, TellerCapability>;
