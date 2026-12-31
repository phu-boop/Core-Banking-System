"use client";

import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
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
  validateCreateLifecycleInput,
} from "@corebank/api-contracts/account-lifecycle";
import type {
  AccountLifecycleAction,
  AccountLifecycleList,
  AccountLifecycleRequest,
  AccountLifecycleStatus,
} from "@corebank/api-contracts/account-lifecycle";

const ACTIONS: AccountLifecycleAction[] = ["BLOCK", "UNBLOCK", "CLOSE"];
const STATUS_OPTIONS: Array<"" | AccountLifecycleStatus> = [
  "",
  "PENDING_APPROVAL",
  "COMPLETED",
  "REJECTED",
  "CANCELLED",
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

export function AccountLifecycleWorkspace() {
  const [accountId, setAccountId] = useState("");
  const [action, setAction] = useState<AccountLifecycleAction>("BLOCK");
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [created, setCreated] = useState<AccountLifecycleRequest | null>(null);
  const [statusFilter, setStatusFilter] = useState<"" | AccountLifecycleStatus>("");
  const [refreshKey, setRefreshKey] = useState(0);
  const [listState, setListState] = useState<ListState>({ status: "loading" });
  const idempotencyRef = useRef<{ fingerprint: string; key: string } | null>(null);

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

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;

    const validated = validateCreateLifecycleInput({ accountId, action, reason });
    if (!validated) {
      setFormError("Vui lòng nhập Account ID (UUID hợp lệ), chọn thao tác và lý do (1–120 ký tự).");
      return;
    }

    const fingerprint = JSON.stringify(validated);
    if (!idempotencyRef.current || idempotencyRef.current.fingerprint !== fingerprint) {
      idempotencyRef.current = { fingerprint, key: crypto.randomUUID() };
    }

    setFormError(null);
    setBusy(true);
    try {
      const result = await requestLifecycleBff("/api/account-lifecycle/requests", {
        method: "POST",
        body: validated,
        idempotencyKey: idempotencyRef.current.key,
      });
      if (!result.ok) {
        const message = lifecycleErrorMessage(result.problem?.code, result.error);
        setFormError(message);
        toast.error(message);
        return;
      }
      const raw = (result.payload as { request?: unknown } | null)?.request;
      const parsed = parseLifecycleResponse(raw);
      if (!parsed) {
        setFormError("Phản hồi tạo yêu cầu không hợp lệ.");
        return;
      }
      setCreated(parsed);
      setAccountId("");
      setReason("");
      idempotencyRef.current = null;
      toast.success("Đã gửi yêu cầu thay đổi trạng thái tài khoản (chờ phê duyệt).");
      setRefreshKey((k) => k + 1);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="panel-stack">
      <section className="content-panel" aria-labelledby="lifecycle-form-title">
        <div className="section-heading">
          <div>
            <h2 id="lifecycle-form-title">Khởi tạo yêu cầu vòng đời tài khoản</h2>
            <p className="muted-note">
              Chỉ tạo yêu cầu <code>PENDING_APPROVAL</code>. Tài khoản chỉ đổi trạng thái sau khi Branch Manager
              phê duyệt theo nguyên tắc maker-checker.
            </p>
          </div>
        </div>

        <form className="bank-form" onSubmit={(e) => void handleSubmit(e)} noValidate>
          <label>
            Account ID (UUID) <span aria-hidden="true">*</span>
            <input
              required
              value={accountId}
              onChange={(e) => setAccountId(e.target.value)}
              placeholder="4338db63-0776-4da7-b612-583f31a69334"
            />
          </label>
          <label>
            Hành động <span aria-hidden="true">*</span>
            <select
              value={action}
              onChange={(e) => setAction(e.target.value as AccountLifecycleAction)}
            >
              {ACTIONS.map((opt) => (
                <option key={opt} value={opt}>
                  {lifecycleActionLabel(opt)} ({opt})
                </option>
              ))}
            </select>
          </label>
          <label>
            Lý do (tối đa 120 ký tự) <span aria-hidden="true">*</span>
            <textarea
              maxLength={120}
              required
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="Khách báo nghi ngờ lộ thông tin / Đóng theo yêu cầu KH..."
            />
          </label>

          {formError ? <p className="field-error" role="alert">{formError}</p> : null}

          <div className="form-actions">
            <button className="bank-button" disabled={busy} type="submit">
              {busy ? "Đang gửi yêu cầu…" : "Gửi yêu cầu"}
            </button>
          </div>
        </form>

        {created ? (
          <div className="state-box" role="status">
            <strong>Đã tạo yêu cầu {created.requestId}</strong>
            <p>
              Số TK: <code>{created.maskedAccountNumber}</code> ·{" "}
              {lifecycleActionLabel(created.action)} ({created.fromStatus} → {created.targetStatus}) ·{" "}
              <StatusBadge tone={lifecycleStatusTone(created.status)}>
                {lifecycleStatusLabel(created.status)}
              </StatusBadge>
            </p>
          </div>
        ) : null}
      </section>

      <section className="content-panel" aria-labelledby="lifecycle-list-title">
        <div className="section-heading">
          <div>
            <h2 id="lifecycle-list-title">Danh sách yêu cầu trong chi nhánh</h2>
            <p className="muted-note">Số tài khoản luôn được che (chỉ hiện 4 ký tự cuối).</p>
          </div>
          <div className="form-actions">
            <select
              aria-label="Lọc trạng thái"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value as "" | AccountLifecycleStatus)}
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
          <p className="muted-note">Chưa có yêu cầu vòng đời tài khoản nào trong chi nhánh.</p>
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
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : null}
      </section>
    </div>
  );
}
