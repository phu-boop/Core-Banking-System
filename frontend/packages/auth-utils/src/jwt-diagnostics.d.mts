export type SafeJwtDiagnostics = {
  issuer: string | null;
  audience: string | string[] | null;
  azp: string | null;
  expiresAt: number | null;
  isExpired: boolean | null;
};

export function getSafeJwtDiagnostics(token: string, nowMs?: number): SafeJwtDiagnostics | null;
export function logDevJwtDiagnostics(portal: string, accessToken: string | undefined): void;
