export type PortalChannel = "internet" | "admin" | "teller";

export type ChannelDeniedReason =
  | "wrong_channel"
  | "identity_not_active"
  | "identity_unavailable";

export type ChannelGrant = {
  permission: string;
  scopeType: string;
  scopeId?: string | null;
};

export type ChannelAccessResult =
  | { allowed: true }
  | { allowed: false; reason: ChannelDeniedReason };

export declare const TELLER_REQUIRED_GRANTS: readonly string[];
export declare const ADMIN_REQUIRED_GRANTS: readonly string[];
export declare const STAFF_ONLY_GRANTS: readonly string[];
export declare const CUSTOMER_SELF_GRANTS: readonly string[];

export declare function evaluateChannelAccess(
  channel: PortalChannel,
  input?: { grants?: readonly ChannelGrant[]; accessToken?: string },
): ChannelAccessResult;

export declare function verifyChannelAccess(input: {
  channel: PortalChannel;
  identityBaseUrl: string | undefined;
  accessToken: string | undefined;
  isProduction?: boolean;
  fetchImpl?: typeof fetch;
  timeoutMs?: number;
}): Promise<ChannelAccessResult>;

export declare function channelDeniedCopy(
  channel: PortalChannel,
  reason?: string,
): { title: string; description: string };
