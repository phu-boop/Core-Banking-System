"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  parseProvisioningResponse,
  provisioningRequestTypeLabel,
  provisioningStatusLabel,
  provisioningStatusTone,
  requestProvisioningBff,
} from "@corebank/api-contracts/user-provisioning";
import type { ProvisioningRequest } from "@corebank/api-contracts/user-provisioning";
import { ProvisioningErrorNotice, type ProvisioningErrorState } from "./provisioning-error-notice";
import { toastForError } from "@/lib/api-error";

type DetailState =
  | { status: "loading" }
  | { status: "ready"; request: ProvisioningRequest }
  | { status: "error"; error: ProvisioningErrorState };

function formatDate(value: string | null): string {
  if (!value) return "—";
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

export function ProvisioningRequestDetail({ requestId }: { requestId: string }) {
  const [state, setState] = useState<DetailState>({ status: "loading" });
  const [refreshKey, setRefreshKey] = useState(0);
  const [cancelling, setCancelling] = useState(false);
  const [actionError, setActionError] = useState<ProvisioningErrorState | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const cancellationKey = useRef<string | null>(null);

  useEffect(() => {
    let active = true;
    void requestProvisioningBff(`/api/user-provisioning/requests/${requestId}`)
      .then((result) => {
        if (!active) return;
        if (!result.ok) {
          const errorState: ProvisioningErrorState = {
            status: result.status,
            error: result.error,
            ...(result.code ? { code: result.code } : {}),
          };
          toastForError(result.error, undefined, {});
          setState({ status: "error", error: errorState });
          return;
        }
        const raw = (result.payload as { request?: unknown } | null)?.request;
        const request = parseProvisioningResponse(raw);
        if (!request) {
          toastForError("invalid_response", undefined, {});
          setState({ status: "error", error: { status: 502, error: "invalid_response" } });
          return;
        }
        setState({ status: "ready", request });
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof TypeError) {
          toastForError("unavailable", undefined, {});
          setState({ status: "error", error: { status: 503, error: "unavailable" } });
          return;
        }
        throw cause;
      });
    return () => {
      active = false;
    };
  }, [requestId, refreshKey]);

  async function cancelRequest() {
    if (cancelling || !window.confirm("Bạn có chắc muốn hủy yêu cầu đang chờ duyệt này?")) return;
    setCancelling(true);
    setActionError(null);
    setSuccessMessage(null);
    cancellationKey.current ??= crypto.randomUUID();
    try {
      const result = await requestProvisioningBff(
        `/api/user-provisioning/requests/${requestId}/cancel`,
        { method: "POST", idempotencyKey: cancellationKey.current },
      );
      if (!result.ok) {
        setActionError({
          status: result.status,
          error: result.error,
          ...(result.code ? { code: result.code } : {}),
        });
        toastForError(result.error, undefined, {
          "forbidden": "Chỉ người tạo request mới được hủy yêu cầu này",
          "conflict": "Yêu cầu đã được xử lý hoặc không còn chờ duyệt",
          "unavailable": "Dịch vụ tạm thời không khả dụng; có thể thử lại an toàn",
        });
        return;
      }
      const raw = (result.payload as { request?: unknown } | null)?.request;
      const updated = parseProvisioningResponse(raw);
      if (!updated) {
        setActionError({ status: 502, error: "invalid_response" });
        toastForError("invalid_response", undefined, {});
        return;
      }
      setState({ status: "ready", request: updated });
      setSuccessMessage("Đã hủy yêu cầu. Thao tác đã được ghi audit.");
      cancellationKey.current = null;
    } finally {
      setCancelling(false);
    }
  }

  if (state.status === "loading") {
    return <section className="bank-panel state-box" role="status">Đang tải yêu cầu…</section>;
  }
  if (state.status === "error") {
    return (
      <section className="bank-panel">
        <ProvisioningErrorNotice error={state.error} />
        <div className="form-actions" style={{ padding: "0 22px 18px" }}>
          <button
            className="bank-button secondary"
            onClick={() => {
              setState({ status: "loading" });
              setRefreshKey((value) => value + 1);
            }}
            type="button"
          >
            Thử lại
          </button>
          <Link className="bank-button secondary" href="/user-provisioning">
            Về danh sách
          </Link>
        </div>
      </section>
    );
  }

  const request = state.request;
  return (
    <section className="bank-panel" aria-labelledby="request-detail-title">
      <div className="panel-heading">
        <div>
          <p className="eyebrow">YÊU CẦU USER PROVISIONING</p>
          <h2 id="request-detail-title">
            <code>{request.requestId}</code>
          </h2>
        </div>
        <div className="blocked-feature-status">
          <StatusBadge tone={provisioningStatusTone(request.status)}>
            {provisioningStatusLabel(request.status)}
          </StatusBadge>
          <StatusBadge>{request.status}</StatusBadge>
        </div>
      </div>
      <div className="form-actions" style={{ padding: "0 22px 14px" }}>
        <button
          className="bank-button secondary"
          onClick={() => {
            setState({ status: "loading" });
            setRefreshKey((value) => value + 1);
          }}
          type="button"
        >
          Tải lại
        </button>
        <Link className="bank-button secondary" href="/user-provisioning">
          Về danh sách
        </Link>
      </div>
      {successMessage ? (
        <div className="state-box alert-success" role="status">
          <strong>{successMessage}</strong>
        </div>
      ) : null}
      {actionError ? <ProvisioningErrorNotice error={actionError} /> : null}
      <dl className="detail-list">
        <div>
          <dt>Loại yêu cầu</dt>
          <dd>{provisioningRequestTypeLabel(request.requestType)}</dd>
        </div>
        <div>
          <dt>Chi nhánh</dt>
          <dd><code>{request.branchId}</code></dd>
        </div>
        <div>
          <dt>Username</dt>
          <dd>{request.username}</dd>
        </div>
        <div>
          <dt>Email</dt>
          <dd>{request.email}</dd>
        </div>
        <div>
          <dt>KYC reference</dt>
          <dd>{request.kycReference}</dd>
        </div>
        <div>
          <dt>Customer request reference</dt>
          <dd>{request.customerRequestReference}</dd>
        </div>
        <div>
          <dt>Party ID</dt>
          <dd>{request.partyId ? <code>{request.partyId}</code> : "—"}</dd>
        </div>
        <div>
          <dt>Keycloak user ID</dt>
          <dd>{request.keycloakUserId ? <code>{request.keycloakUserId}</code> : "—"}</dd>
        </div>
        <div>
          <dt>Ngày tạo</dt>
          <dd>{formatDate(request.createdAt)}</dd>
        </div>
        <div>
          <dt>Cập nhật gần nhất</dt>
          <dd>{formatDate(request.updatedAt)}</dd>
        </div>
        <div>
          <dt>Thời điểm apply</dt>
          <dd>{formatDate(request.appliedAt)}</dd>
        </div>
        <div>
          <dt>Thời điểm kích hoạt</dt>
          <dd>{formatDate(request.activatedAt)}</dd>
        </div>
        {request.decision ? (
          <div>
            <dt>Quyết định</dt>
            <dd>
              {request.decision.decision === "APPROVE" ? "APPROVE" : "REJECT"}
              {request.decision.reason ? ` — ${request.decision.reason}` : ""} (
              {formatDate(request.decision.decidedAt)})
            </dd>
          </div>
        ) : null}
      </dl>
      {request.status === "PARTIAL" ? (
        <p className="muted-note" style={{ padding: "0 22px 18px" }}>
          Apply đã tạo một phần tài nguyên nhưng còn lỗi; IAM operator cần xử lý lại trước khi kích hoạt.
        </p>
      ) : null}
      {request.status === "PENDING_APPROVAL" ? (
        <div className="action-panel">
          <p className="muted-note">
            Người tạo chỉ có thể hủy yêu cầu trước khi có quyết định duyệt/từ chối.
          </p>
          <div className="form-actions">
            <button
              className="bank-button danger"
              disabled={cancelling}
              onClick={() => void cancelRequest()}
              type="button"
            >
              {cancelling ? "Đang hủy…" : "Hủy yêu cầu"}
            </button>
          </div>
        </div>
      ) : null}
      {request.status === "COMPLETED" ? (
        <p className="muted-note" style={{ padding: "0 22px 18px" }}>
          User đã được kích hoạt và có thể đăng nhập; vẫn phải đổi mật khẩu ở lần đăng nhập đầu tiên.
        </p>
      ) : null}
    </section>
  );
}
