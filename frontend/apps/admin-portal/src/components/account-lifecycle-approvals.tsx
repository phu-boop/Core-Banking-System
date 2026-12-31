"use client";

import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  lifecycleActionLabel,
  lifecycleErrorMessage,
  lifecycleStatusLabel,
  lifecycleStatusTone,
  parseLifecycleListResponse,
  parseLifecycleResponse,
  requestLifecycleBff,
  validateLifecycleDecisionInput,
} from "@corebank/api-contracts/account-lifecycle";
import type {
  AccountLifecycleDecisionType,
  AccountLifecycleList,
  AccountLifecycleRequest,
  AccountLifecycleStatus,
} from "@corebank/api-contracts/account-lifecycle";

const STATUS_OPTIONS: Array<"" | AccountLifecycleStatus> = [
  "PENDING_APPROVAL",
  "COMPLETED",
  "REJECTED",
  "CANCELLED",
  "",
];

type ListState =
  | { status: "loading" }
  | { status: "ready"; list: AccountLifecycleList }
  | { status: "error"; message: string; correlationId?: string };

function formatDate(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

export function AccountLifecycleApprovals() {
  const [statusFilter, setStatusFilter] = useState<"" | AccountLifecycleStatus>("PENDING_APPROVAL");
  const [refreshKey, setRefreshKey] = useState(0);
  const [listState, setListState] = useState<ListState>({ status: "loading" });
  const [selected, setSelected] = useState<AccountLifecycleRequest | null>(null);
  const [reason, setReason] = useState("");
  const [busyDecision, setBusyDecision] = useState<AccountLifecycleDecisionType | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const decisionKeyRef = useRef<{ fingerprint: string; key: string } | null>(null);

  useEffect(() => {
    let active = true;
    const params = new URLSearchParams({ page: "0", size: "20" });
    if (statusFilter) params.set("status", statusFilter);

    void requestLifecycleBff(`/api/account-lifecycle/requests?${params.toString()}`)
      .then((result) => {
        if (!active) return;
        if (!result.ok) {
          setListState({
            status: "error",
            message: lifecycleErrorMessage(result.problem?.code, result.error),
            correlationId: result.problem?.correlationId,
          });
          return;
        }
        const parsed = parseLifecycleListResponse(result.payload);
        if (!parsed) {
          setListState({ status: "error", message: "Phản hồi danh sách không hợp lệ." });
          return;
        }
        setListState({ status: "ready", list: parsed });
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof TypeError) {
          setListState({ status: "error", message: "Account Service tạm thời không khả dụng." });
          return;
        }
        throw cause;
      });

    return () => {
      active = false;
    };
  }, [statusFilter, refreshKey]);

  async function decide(requestId: string, decision: AccountLifecycleDecisionType) {
    if (busyDecision) return;
    const validated = validateLifecycleDecisionInput({
      decision,
      reason: reason.trim() || undefined,
    });
    if (!validated) {
      setActionError("Vui lòng nhập lý do từ chối (tối đa 500 ký tự).");
      return;
    }

    const fingerprint = JSON.stringify({ requestId, ...validated });
    if (!decisionKeyRef.current || decisionKeyRef.current.fingerprint !== fingerprint) {
      decisionKeyRef.current = { fingerprint, key: crypto.randomUUID() };
    }

    setActionError(null);
    setBusyDecision(decision);
    try {
      const result = await requestLifecycleBff(
        `/api/account-lifecycle/requests/${encodeURIComponent(requestId)}/decisions`,
        {
          method: "POST",
          body: validated,
          idempotencyKey: decisionKeyRef.current.key,
        },
      );
      if (!result.ok) {
        const message = lifecycleErrorMessage(result.problem?.code, result.error);
        setActionError(message);
        toast.error(message);
        return;
      }
      const raw = (result.payload as { request?: unknown } | null)?.request;
      const updated = parseLifecycleResponse(raw);
      if (!updated) {
        setActionError("Phản hồi phê duyệt không hợp lệ.");
        return;
      }
      toast.success(
        updated.status === "COMPLETED"
          ? `Đã phê duyệt: ${updated.fromStatus} → ${updated.targetStatus}.`
          : "Đã từ chối yêu cầu vòng đời tài khoản.",
      );
      decisionKeyRef.current = null;
      setSelected(null);
      setReason("");
      setRefreshKey((k) => k + 1);
    } finally {
      setBusyDecision(null);
    }
  }

  return (
    <div className="panel-stack">
      <section className="content-panel" aria-labelledby="lifecycle-approvals-title">
        <div className="section-heading">
          <div>
            <h2 id="lifecycle-approvals-title">Danh sách yêu cầu vòng đời tài khoản</h2>
            <p className="muted-note">
              Backend kiểm tra grant <code>account-lifecycle:approve</code> và maker-checker trước khi đổi trạng thái.
            </p>
          </div>
          <div className="form-actions">
            <select
              aria-label="Lọc trạng thái"
              value={statusFilter}
              onChange={(e) => {
                setStatusFilter(e.target.value as "" | AccountLifecycleStatus);
                setSelected(null);
              }}
            >
              {STATUS_OPTIONS.map((opt) => (
                <option key={opt || "ALL"} value={opt}>
                  {opt ? lifecycleStatusLabel(opt) : "Tất cả trạng thái"}
                </option>
              ))}
            </select>
            <button
              className="bank-button secondary"
              onClick={() => setRefreshKey((k) => k + 1)}
              type="button"
            >
              Tải lại
            </button>
          </div>
        </div>

        {listState.status === "loading" ? <p className="muted-note">Đang tải danh sách…</p> : null}
        {listState.status === "error" ? (
          <div className="state-box" role="alert">
            <strong>Không tải được danh sách yêu cầu</strong>
            <p>{listState.message}</p>
            {listState.correlationId ? <p className="muted-note">Mã tra cứu: {listState.correlationId}</p> : null}
          </div>
        ) : null}
        {listState.status === "ready" && listState.list.items.length === 0 ? (
          <p className="muted-note">Không có yêu cầu vòng đời tài khoản phù hợp.</p>
        ) : null}
        {listState.status === "ready" && listState.list.items.length > 0 ? (
          <div className="table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Request ID</th>
                  <th>Số TK</th>
                  <th>Hành động</th>
                  <th>Chuyển trạng thái</th>
                  <th>Lý do</th>
                  <th>Trạng thái</th>
                  <th>Ngày tạo</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {listState.list.items.map((item) => (
                  <tr key={item.requestId}>
                    <td><code>{item.requestId.slice(0, 8)}…</code></td>
                    <td><code>{item.maskedAccountNumber}</code></td>
                    <td>{lifecycleActionLabel(item.action)}</td>
                    <td><code>{item.fromStatus} → {item.targetStatus}</code></td>
                    <td>{item.reason}</td>
                    <td>
                      <StatusBadge tone={lifecycleStatusTone(item.status)}>
                        {lifecycleStatusLabel(item.status)}
                      </StatusBadge>
                    </td>
                    <td>{formatDate(item.createdAt)}</td>
                    <td>
                      {item.status === "PENDING_APPROVAL" ? (
                        <button
                          className="bank-button secondary"
                          onClick={() => {
                            setSelected(item);
                            setReason("");
                            setActionError(null);
                          }}
                          type="button"
                        >
                          Xem &amp; Duyệt
                        </button>
                      ) : (
                        <span className="muted-note">—</span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : null}
      </section>

      {selected ? (
        <section className="content-panel" aria-labelledby="lc-decision-title">
          <div className="section-heading">
            <div>
              <h2 id="lc-decision-title">Phê duyệt yêu cầu {selected.requestId}</h2>
              <p className="muted-note">
                Số TK: <code>{selected.maskedAccountNumber}</code> ·{" "}
                {lifecycleActionLabel(selected.action)} ({selected.fromStatus} → {selected.targetStatus}) ·
                Lý do: <strong>{selected.reason}</strong>
              </p>
            </div>
          </div>

          <div className="bank-form">
            <label>
              Lý do / ghi chú phê duyệt (bắt buộc khi từ chối)
              <textarea
                maxLength={500}
                value={reason}
                onChange={(e) => {
                  setReason(e.target.value);
                  setActionError(null);
                }}
                placeholder="Đã xác minh hồ sơ / Chưa đủ căn cứ khóa tài khoản..."
              />
            </label>

            {actionError ? <p className="field-error" role="alert">{actionError}</p> : null}

            <div className="form-actions">
              <button
                className="bank-button"
                disabled={busyDecision !== null}
                onClick={() => void decide(selected.requestId, "APPROVE")}
                type="button"
              >
                {busyDecision === "APPROVE" ? "Đang phê duyệt…" : "APPROVE — Thực hiện"}
              </button>
              <button
                className="bank-button secondary"
                disabled={busyDecision !== null}
                onClick={() => void decide(selected.requestId, "REJECT")}
                type="button"
              >
                {busyDecision === "REJECT" ? "Đang từ chối…" : "REJECT — Từ chối"}
              </button>
              <button
                className="bank-button secondary"
                disabled={busyDecision !== null}
                onClick={() => setSelected(null)}
                type="button"
              >
                Đóng
              </button>
            </div>
          </div>
        </section>
      ) : null}
    </div>
  );
}
