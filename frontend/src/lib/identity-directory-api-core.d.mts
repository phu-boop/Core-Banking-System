import type { IdentityDirectory } from "./identity-directory-response.mjs";

export type IdentityDirectoryLookup =
  | { status: "authenticated"; directory: IdentityDirectory }
  | { status: "unauthorized" }
  | { status: "forbidden" }
  | { status: "configuration-missing" }
  | { status: "unavailable" }
  | { status: "invalid-response" };

export function requestIdentityDirectory(
  url: string,
  accessToken: string,
  request?: typeof fetch,
): Promise<IdentityDirectoryLookup>;
