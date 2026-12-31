import "server-only";
import {
  backendErrorBody,
  callBackendCore,
  type BackendResult,
  type BackendService,
  type BackendProblem,
} from "./bff-interactions.mjs";
import { isSameOriginMutation, isUuid, isValidTransferInput } from "@/lib/request-validation.mjs";

export type { BackendProblem, BackendResult };

export { backendErrorBody, isUuid, isValidTransferInput };

export function callBackend(
  service: BackendService,
  path: string,
  accessToken: string,
  options: { method?: "GET" | "POST"; body?: unknown; idempotencyKey?: string } = {},
): Promise<BackendResult> {
  return callBackendCore({ env: process.env, fetchImpl: fetch }, service, path, accessToken, options);
}

export function sameOriginMutation(request: Request): boolean {
  return isSameOriginMutation(request.headers.get("origin"), process.env.AUTH_URL);
}
