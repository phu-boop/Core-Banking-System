import { toast } from "sonner";

export type ApiProblem = {
  code?: string;
  detail?: string;
  correlationId?: string;
  retryable?: boolean;
};

export type ApiError = {
  error: string;
  problem?: ApiProblem;
};

export function parseProblem(payload: unknown): ApiProblem | undefined {
  if (typeof payload !== "object" || payload === null) return undefined;
  const p = payload as Record<string, unknown>;
  const source = (typeof p["problem"] === "object" && p["problem"] !== null)
    ? (p["problem"] as Record<string, unknown>)
    : p["code"] ?? p["type"] ? p : null;
  if (source === null) return undefined;
  const problem = source as Record<string, unknown>;
  const result: ApiProblem = {};
  if (typeof problem["code"] === "string") result.code = problem["code"];
  if (typeof problem["detail"] === "string") result.detail = problem["detail"];
  if (typeof problem["correlationId"] === "string") result.correlationId = problem["correlationId"];
  if (typeof problem["retryable"] === "boolean") result.retryable = problem["retryable"];
  return result;
}

export function toastForError(
  error: string,
  problem: ApiProblem | undefined,
  fallbacks: Record<string, string>,
): void {
  const correlationId = problem?.correlationId;
  const description = correlationId ? `Mã tra cứu: ${correlationId}` : undefined;
  // Prefer a message registered for the machine-readable problem code.
  const codeMessage = problem?.code ? fallbacks[problem.code] : undefined;
  if (codeMessage) {
    if (problem?.retryable === true) toast.error(codeMessage, { description });
    else toast.warning(codeMessage, { description });
    return;
  }

  switch (error) {
    case "unauthorized":
      toast.error("Phiên đăng nhập hết hạn", { description });
      break;
    case "forbidden":
      toast.error("Không có quyền thực hiện", { description });
      break;
    case "validation-failed":
      toast.warning(
        problem?.detail ?? fallbacks["validation-failed"] ?? "Thông tin không hợp lệ",
        { description },
      );
      break;
    case "conflict":
      toast.warning("Yêu cầu bị trùng lặp", { description });
      break;
    case "business-rejected":
      toast.error(
        problem?.detail ?? fallbacks["business-rejected"] ?? "Yêu cầu bị từ chối",
        { description },
      );
      break;
    case "unavailable":
    case "invalid-response":
    case "configuration-missing":
      toast.error(problem?.detail ?? "Dịch vụ tạm thời không khả dụng", { description });
      break;
    case "KEYCLOAK_BAD_REQUEST":
    case "KEYCLOAK_UNAUTHORIZED":
    case "KEYCLOAK_USER_NOT_FOUND":
      toast.warning("Không thể gửi email đặt mật khẩu. Vui lòng liên hệ ngân hàng.", { description });
      break;
    case "KEYCLOAK_UNAVAILABLE":
      toast.error("Dịch vụ tạm thời không khả dụng. Vui lòng thử lại.", { description });
      break;
    default:
      toast.error(problem?.detail ?? "Đã xảy ra lỗi, vui lòng thử lại", { description });
      break;
  }
}
