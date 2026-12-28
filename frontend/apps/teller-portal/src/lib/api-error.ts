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
  if (typeof p["problem"] !== "object" || p["problem"] === null) return undefined;
  const problem = p["problem"] as Record<string, unknown>;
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

  switch (error) {
    case "unauthorized":
      toast.error("Phiên đăng nhập hết hạn", { description });
      break;
    case "forbidden":
      toast.error("Không có quyền thực hiện", { description });
      break;
    case "validation-failed":
    case "invalid_input":
      toast.warning(
        problem?.detail ?? fallbacks["validation-failed"] ?? "Thông tin không hợp lệ",
        { description },
      );
      break;
    case "conflict":
    case "request_conflict":
    case "idempotency_conflict":
      toast.warning(
        problem?.detail ?? fallbacks["conflict"] ?? "Yêu cầu bị xung đột hoặc trùng lặp",
        { description },
      );
      break;
    case "business-rejected":
    case "request_not_approved":
    case "separation_of_duties":
      toast.error(
        problem?.detail ?? fallbacks["business-rejected"] ?? "Yêu cầu bị từ chối",
        { description },
      );
      break;
    case "unavailable":
    case "configuration_missing":
    case "identity_unavailable":
    case "keycloak_unavailable":
    case "party_unavailable":
    case "branch_unavailable":
      toast.error(
        problem?.detail ?? fallbacks["unavailable"] ?? "Dịch vụ tạm thời không khả dụng",
        { description },
      );
      break;
    case "invalid-response":
    case "invalid_response":
      toast.error("Phản hồi không hợp lệ từ dịch vụ", { description });
      break;
    default:
      toast.error(
        problem?.detail ?? fallbacks[error] ?? "Đã xảy ra lỗi, vui lòng thử lại",
        { description },
      );
      break;
  }
}
