"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { FieldHint } from "@corebank/ui/field-hint";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  parseProvisioningResponse,
  provisioningRequestTypeLabel,
  provisioningStatusLabel,
  provisioningStatusTone,
  requestProvisioningBff,
  validateActivateInput,
  validateDecisionInput,
} from "@corebank/api-contracts/user-provisioning";
import type { ProvisioningRequest } from "@corebank/api-contracts/user-provisioning";
import { ProvisioningErrorNotice, type ProvisioningErrorState } from "./provisioning-error-notice";
import { toastForError } from "@/lib/api-error";

type DetailState =
  | { status: "loading" }
  | { status: "ready"; request: ProvisioningRequest }
  | { status: "error"; error: ProvisioningErrorState };

type BusyAction = "APPROVE" | "REJECT" | "APPLY" | "ACTIVATE";

function formatDate(value: string | null): string {
  if (!value) return "—";
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

function extractRequest(payload: unknown): ProvisioningRequest | null {
  if (typeof payload !== "object" || payload === null || Array.isArray(payload)) return null;
  return parseProvisioningResponse((payload as { request?: unknown }).request);
}

function toErrorState(result: {
  status: number;
  error: string;
  code?: string;
}): ProvisioningErrorState {
  return {
    status: result.status,
    error: result.error,
    ...(result.code ? { code: result.code } : {}),
  };
}

export function AdminRequestDetail({ requestId }: { requestId: string }) {
  const [state, setState] = useState<DetailState>({ status: "loading" });
  const [refreshKey, setRefreshKey] = useState(0);
  const [reason, setReason] = useState("");
  const [activationReference, setActivationReference] = useState("");
  const [activationNote, setActivationNote] = useState("");
  const [localError, setLocalError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<ProvisioningErrorState | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [busyAction, setBusyAction] = useState<BusyAction | null>(null);
  const actionKey = useRef<{ fingerprint: string; key: string } | null>(null);

  useEffect(() => {
    let active = true;
    void requestProvisioningBff(`/api/user-provisioning/requests/${requestId}`)
      .then((result) => {
        if (!active) return;
        if (!result.ok) {
          toastForError(result.error, undefined, {});
          setState({ status: "error", error: toErrorState(result) });
          return;
        }
        const request = extractRequest(result.payload);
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

  function idempotencyKeyFor(fingerprint: string): string {
    if (actionKey.current?.fingerprint !== fingerprint) {
      actionKey.current = { fingerprint, key: crypto.randomUUID() };
    }
    return actionKey.current.key;
  }

  function applyUpdatedRequest(updated: ProvisioningRequest, message: string) {
    setState({ status: "ready", request: updated });
    setSuccessMessage(message);
    setActionError(null);
    setLocalError(null);
    actionKey.current = null;
  }

  async function submitDecision(decision: "APPROVE" | "REJECT") {
    if (busyAction) return;
    const candidate = {
      decision,
      ...(reason.trim() ? { reason } : {}),
    };
    const validated = validateDecisionInput(candidate);
    if (!validated) {
      setLocalError(
        decision === "REJECT"
          ? "Từ chối bắt buộc nhập lý do (tối đa 500 ký tự)."
          : "Lý do phê duyệt tối đa 500 ký tự.",
      );
      return;
    }
    setLocalError(null);
    setActionError(null);
    setSuccessMessage(null);
    setBusyAction(decision);
    try {
      const result = await requestProvisioningBff(
        `/api/user-provisioning/requests/${requestId}/decisions`,
        {
          method: "POST",
          body: validated,
          idempotencyKey: idempotencyKeyFor(
            `decision:${requestId}:${JSON.stringify(validated)}`,
          ),
        },
      );
      if (!result.ok) {
        setActionError(toErrorState(result));
        toastForError(result.error, undefined, {
          "separation_of_duties": "Người duyệt phải khác người tạo yêu cầu",
          "conflict": "Yêu cầu không còn ở trạng thái chờ duyệt",
          "forbidden": "Không có quyền duyệt yêu cầu này",
        });
        return;
      }
      const updated = extractRequest(result.payload);
      if (!updated) {
        setActionError({ status: 502, error: "invalid_response" });
        toastForError("invalid_response", undefined, {});
        return;
      }
      setReason("");
      applyUpdatedRequest(
        updated,
        decision === "APPROVE"
          ? "Đã phê duyệt yêu cầu. IAM operator có thể apply."
          : "Đã từ chối yêu cầu.",
      );
    } finally {
      setBusyAction(null);
    }
  }

  async function submitApply() {
    if (busyAction) return;
    setLocalError(null);
    setActionError(null);
    setSuccessMessage(null);
    setBusyAction("APPLY");
    try {
      const result = await requestProvisioningBff(
        `/api/user-provisioning/requests/${requestId}/apply`,
        {
          method: "POST",
          idempotencyKey: idempotencyKeyFor(`apply:${requestId}`),
        },
      );
      if (!result.ok) {
        setActionError(toErrorState(result));
        toastForError(result.error, undefined, {
          "separation_of_duties": "Operator phải khác người tạo và người duyệt yêu cầu",
          "request_not_approved": "Yêu cầu chưa được phê duyệt",
          "conflict": "Yêu cầu không thể apply lại ở trạng thái hiện tại",
          "unavailable": "Keycloak hoặc Party service chưa khả dụng, thử lại sau",
        });
        return;
      }
      const updated = extractRequest(result.payload);
      if (!updated) {
        setActionError({ status: 502, error: "invalid_response" });
        toastForError("invalid_response", undefined, {});
        return;
      }
      applyUpdatedRequest(
        updated,
        "Apply hoàn tất. Yêu cầu đã sẵn sàng để kích hoạt.",
      );
    } finally {
      setBusyAction(null);
    }
  }

  async function submitActivate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busyAction) return;
    const candidate = {
      activationReference,
      ...(activationNote.trim() ? { note: activationNote } : {}),
    };
    const validated = validateActivateInput(candidate);
    if (!validated) {
      setLocalError("Cần nhập activation reference (tối đa 128 ký tự); ghi chú tối đa 500 ký tự.");
      return;
    }
    setLocalError(null);
    setActionError(null);
    setSuccessMessage(null);
    setBusyAction("ACTIVATE");
    try {
      const result = await requestProvisioningBff(
        `/api/user-provisioning/requests/${requestId}/activate`,
        {
          method: "POST",
          body: validated,
          idempotencyKey: idempotencyKeyFor(
            `activate:${requestId}:${JSON.stringify(validated)}`,
          ),
        },
      );
      if (!result.ok) {
        setActionError(toErrorState(result));
        toastForError(result.error, undefined, {
          "separation_of_duties": "Operator phải khác người tạo và người duyệt yêu cầu",
          "conflict": "Yêu cầu không thể activate ở trạng thái hiện tại",
          "unavailable": "Keycloak chưa khả dụng, thử lại sau",
        });
        return;
      }
      const updated = extractRequest(result.payload);
      if (!updated) {
        setActionError({ status: 502, error: "invalid_response" });
        toastForError("invalid_response", undefined, {});
        return;
      }
      setActivationReference("");
      setActivationNote("");
      applyUpdatedRequest(
        updated,
        "Đã kích hoạt user. User phải đổi mật khẩu ở lần đăng nhập đầu tiên.",
      );
    } finally {
      setBusyAction(null);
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
            Về danh sách duyệt
          </Link>
          <Link className="bank-button secondary" href="/user-provisioning/operations">
            Về vận hành IAM
          </Link>
        </div>
      </section>
    );
  }

  const request = state.request;
  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="admin-detail-title">
        <div className="panel-heading">
          <div>
            <p className="eyebrow">YÊU CẦU USER PROVISIONING</p>
            <h2 id="admin-detail-title"><code>{request.requestId}</code></h2>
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
              setSuccessMessage(null);
              setActionError(null);
              setLocalError(null);
              setState({ status: "loading" });
              setRefreshKey((value) => value + 1);
            }}
            type="button"
          >
            Tải lại trạng thái
          </button>
          <Link className="bank-button secondary" href="/user-provisioning">
            Danh sách duyệt
          </Link>
          <Link className="bank-button secondary" href="/user-provisioning/operations">
            Vận hành IAM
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
      </section>

      {request.status === "PENDING_APPROVAL" ? (
        <section className="bank-panel" aria-labelledby="decision-action-title">
          <div className="panel-heading">
            <h2 id="decision-action-title">Phê duyệt / từ chối yêu cầu</h2>
            <StatusBadge tone="warning">MAKER-CHECKER</StatusBadge>
          </div>
          <div className="bank-form">
            <p className="muted-note">
              Cần grant <code>user-provisioning:approve</code> trên chi nhánh và Identity mapping active. Người duyệt
              phải khác người tạo yêu cầu; quyền được backend xác minh, không dựa vào giao diện.
            </p>
            <label>
              Lý do (bắt buộc khi REJECT, tối đa 500 ký tự)
              <textarea
                disabled={busyAction !== null}
                maxLength={500}
                rows={3}
                value={reason}
                onChange={(event) => setReason(event.target.value)}
              />
            </label>
            {localError ? <p className="field-error" role="alert">{localError}</p> : null}
            <div className="form-actions">
              <button
                className="bank-button"
                disabled={busyAction !== null}
                onClick={() => void submitDecision("APPROVE")}
                type="button"
              >
                {busyAction === "APPROVE" ? "Đang duyệt…" : "APPROVE — Phê duyệt"}
              </button>
              <button
                className="bank-button danger"
                disabled={busyAction !== null}
                onClick={() => void submitDecision("REJECT")}
                type="button"
              >
                {busyAction === "REJECT" ? "Đang từ chối…" : "REJECT — Từ chối"}
              </button>
            </div>
          </div>
        </section>
      ) : null}

      {request.status === "APPROVED" || request.status === "PARTIAL" ? (
        <section className="bank-panel" aria-labelledby="apply-action-title">
          <div className="panel-heading">
            <h2 id="apply-action-title">
              {request.status === "PARTIAL" ? "Xử lý lại apply" : "Apply yêu cầu"}
            </h2>
            <StatusBadge tone={request.status === "PARTIAL" ? "danger" : "warning"}>
              IAM OPERATOR
            </StatusBadge>
          </div>
          <div className="action-panel">
            <p className="muted-note">
              Apply tạo Party (nếu NEW_CUSTOMER), Keycloak user disabled, Identity mapping và role ban đầu (nếu có).
              Cần Keycloak client role <code>operator</code>, Identity mapping active và separation of duties; backend
              kiểm tra lại toàn bộ.
            </p>
            {request.status === "PARTIAL" ? (
              <p className="muted-note">
                Yêu cầu đang ở trạng thái PARTIAL do lần apply trước lỗi một phần. Dùng cùng Idempotency-Key khi thử
                lại để tránh tạo trùng tài nguyên.
              </p>
            ) : null}
            <div className="form-actions">
              <button
                className="bank-button"
                disabled={busyAction !== null}
                onClick={() => void submitApply()}
                type="button"
              >
                {busyAction === "APPLY"
                  ? "Đang apply…"
                  : request.status === "PARTIAL"
                    ? "Retry apply"
                    : "Apply yêu cầu"}
              </button>
            </div>
          </div>
        </section>
      ) : null}

      {request.status === "READY_TO_ACTIVATE" ? (
        <section className="bank-panel" aria-labelledby="activate-action-title">
          <div className="panel-heading">
            <h2 id="activate-action-title">Kích hoạt user</h2>
            <StatusBadge tone="warning">READY TO ACTIVATE</StatusBadge>
          </div>
          <form className="bank-form" onSubmit={(event) => void submitActivate(event)} noValidate>
            <p className="muted-note">
              Kích hoạt Keycloak user đã tạo (đang disabled). Backend kiểm tra trạng thái, <code>UPDATE_PASSWORD</code>{" "}
              còn bắt buộc và separation of duties; cần client role <code>operator</code> + Identity mapping active.
            </p>
            <label>
              <span className="field-label-inline">
                <span>
                  Activation reference <span aria-hidden="true">*</span>
                </span>
                <FieldHint
                  tone="danger"
                  badge="Chưa tích hợp"
                  label="Giải thích Activation reference"
                  text="Chưa tích hợp luồng OTP/email kích hoạt tự động. Hiện nhập mã biên bản hoặc ticket xác minh trước khi bật tài khoản Keycloak (tối đa 128 ký tự)."
                  example="ACT-HCM001-20270103-001"
                />
              </span>
              <input
                autoComplete="off"
                disabled={busyAction !== null}
                maxLength={128}
                placeholder="vd: ACT-HCM001-20270103-001"
                onChange={(event) => setActivationReference(event.target.value)}
                value={activationReference}
              />
            </label>
            <label>
              Ghi chú (tùy chọn, tối đa 500 ký tự)
              <textarea
                disabled={busyAction !== null}
                maxLength={500}
                rows={2}
                value={activationNote}
                onChange={(event) => setActivationNote(event.target.value)}
              />
            </label>
            {localError ? <p className="field-error" role="alert">{localError}</p> : null}
            <div className="form-actions">
              <button className="bank-button" disabled={busyAction !== null} type="submit">
                {busyAction === "ACTIVATE" ? "Đang kích hoạt…" : "Activate user"}
              </button>
            </div>
          </form>
        </section>
      ) : null}

      {request.status === "COMPLETED" || request.status === "REJECTED" || request.status === "CANCELLED" ? (
        <section className="bank-panel">
          <div className="state-box">
            <strong>Yêu cầu đã kết thúc ({request.status})</strong>
            <p className="muted-note">Không còn thao tác phê duyệt, apply hoặc activate cho yêu cầu này.</p>
          </div>
        </section>
      ) : null}
    </div>
  );
}
