"use client";

import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  accountOpeningErrorMessage,
  accountOpeningStatusLabel,
  accountOpeningStatusTone,
  parseAccountOpeningListResponse,
  parseAccountOpeningResponse,
  requestAccountOpeningBff,
  validateAccountOpeningDecisionInput,
} from "@corebank/api-contracts/account-opening";
import type {
  AccountOpeningDecisionType,
  AccountOpeningList,
  AccountOpeningStatus,
  AccountOpeningSummary,
} from "@corebank/api-contracts/account-opening";

const STATUS_OPTIONS: Array<"" | AccountOpeningStatus> = [
  "PENDING_APPROVAL",
  "COMPLETED",
  "REJECTED",
  "CANCELLED",
  "",
];

type ListState =
  | { status: "loading" }
  | { status: "ready"; branchId: string | null; list: AccountOpeningList }
  | { status: "error"; message: string; correlationId?: string };

function formatDate(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

export function AccountOpeningApprovals() {
  const [statusFilter, setStatusFilter] = useState<"" | AccountOpeningStatus>("PENDING_APPROVAL");
  const [refreshKey, setRefreshKey] = useState(0);
  const [listState, setListState] = useState<ListState>({ status: "loading" });
  const [selected, setSelected] = useState<AccountOpeningSummary | null>(null);
  const [reason, setReason] = useState("");
  const [busyDecision, setBusyDecision] = useState<AccountOpeningDecisionType | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const decisionKeyRef = useRef<{ fingerprint: string; key: string } | null>(null);

  useEffect(() => {
    let active = true;
    const params = new URLSearchParams({ page: "0", size: "20" });
    if (statusFilter) params.set("status", statusFilter);

    void requestAccountOpeningBff(`/api/account-opening/requests?${params.toString()}`)
      .then((result) => {
        if (!active) return;
        if (!result.ok) {
          setListState({
            status: "error",
            message: accountOpeningErrorMessage(result.problem?.code, result.error),
            correlationId: result.problem?.correlationId,
          });
          return;
        }
        const parsed = parseAccountOpeningListResponse(result.payload);
        if (!parsed) {
          setListState({
            status: "error",
            message: "Phản hồi danh sách không hợp lệ từ dịch vụ.",
          });
          return;
        }
        const branchId = typeof result.payload === "object" && result.payload !== null
          && typeof (result.payload as { branchId?: unknown }).branchId === "string"
          ? (result.payload as { branchId: string }).branchId
          : null;
        setListState({ status: "ready", branchId, list: parsed });
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof TypeError) {
          setListState({
            status: "error",
            message: "Account Service tạm thời không khả dụng.",
          });
          return;
        }
        throw cause;
      });

    return () => {
      active = false;
    };
  }, [statusFilter, refreshKey]);

  async function decide(requestId: string, decision: AccountOpeningDecisionType) {
    if (busyDecision) return;

    const validated = validateAccountOpeningDecisionInput({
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
      const result = await requestAccountOpeningBff(
        `/api/account-opening/requests/${encodeURIComponent(requestId)}/decisions`,
        {
          method: "POST",
          body: validated,
          idempotencyKey: decisionKeyRef.current.key,
        },
      );
      if (!result.ok) {
        const message = accountOpeningErrorMessage(result.problem?.code, result.error);
        setActionError(message);
        toast.error(message, {
          description: result.problem?.correlationId
            ? `Mã tra cứu: ${result.problem.correlationId}`
            : undefined,
        });
        return;
      }
      const rawRequest = (result.payload as { request?: unknown } | null)?.request;
      const updated = parseAccountOpeningResponse(rawRequest);
      if (!updated) {
        setActionError("Phản hồi phê duyệt không hợp lệ từ dịch vụ.");
        return;
      }
      toast.success(
        updated.status === "COMPLETED"
          ? "Đã phê duyệt và tạo tài khoản thành công."
          : "Đã từ chối yêu cầu mở tài khoản.",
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
      <section className="content-panel" aria-labelledby="account-approvals-title">
        <div className="section-heading">
          <div>
            <h2 id="account-approvals-title">Danh sách yêu cầu mở tài khoản</h2>
            <p className="muted-note">
              Mặc định hiển thị <code>PENDING_APPROVAL</code>. Backend kiểm tra grant{" "}
              <code>account-opening:approve</code> và nguyên tắc maker-checker.
            </p>
          </div>
          <div className="form-actions">
            <select
              aria-label="Lọc trạng thái"
              value={statusFilter}
              onChange={(e) => {
                setStatusFilter(e.target.value as "" | AccountOpeningStatus);
                setSelected(null);
              }}
            >
              {STATUS_OPTIONS.map((opt) => (
                <option key={opt || "ALL"} value={opt}>
                  {opt ? accountOpeningStatusLabel(opt) : "Tất cả trạng thái"}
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
          <p className="muted-note">Không có yêu cầu mở tài khoản phù hợp.</p>
        ) : null}
        {listState.status === "ready" && listState.list.items.length > 0 ? (
          <div className="table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Request ID</th>
                  <th>Party ID</th>
                  <th>Số TK (masked)</th>
                  <th>KYC Ref</th>
                  <th>Trạng thái</th>
                  <th>Ngày tạo</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {listState.list.items.map((item) => (
                  <tr key={item.requestId}>
                    <td><code>{item.requestId.slice(0, 8)}…</code></td>
                    <td><code>{item.partyId.slice(0, 8)}…</code></td>
                    <td><code>{item.maskedAccountNumber}</code></td>
                    <td>{item.kycReference}</td>
                    <td>
                      <StatusBadge tone={accountOpeningStatusTone(item.status)}>
                        {accountOpeningStatusLabel(item.status)}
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
        <section className="content-panel" aria-labelledby="decision-panel-title">
          <div className="section-heading">
            <div>
              <h2 id="decision-panel-title">Phê duyệt yêu cầu {selected.requestId}</h2>
              <p className="muted-note">
                Party: <code>{selected.partyId}</code> · Số TK: <code>{selected.maskedAccountNumber}</code> · KYC:{" "}
                <code>{selected.kycReference}</code> · Ref: <code>{selected.customerRequestReference}</code>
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
                placeholder="Đã đối chiếu KYC hợp lệ / Thiếu giấy tờ định danh..."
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
                {busyDecision === "APPROVE" ? "Đang phê duyệt…" : "APPROVE — Tạo tài khoản"}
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
