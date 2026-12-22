export type TellerCapability = {
  title: string;
  summary: string;
  reason: string;
  requiredBackendWork: string;
};

export const tellerCapabilities: Record<string, TellerCapability>;
