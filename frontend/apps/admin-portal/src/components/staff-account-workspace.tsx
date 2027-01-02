"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  parseStaffAccountList,
  STAFF_ACCOUNT_STATUSES,
  staffAccountErrorMessage,
  staffAccountStatusLabel,
  staffAccountStatusTone,
} from "@corebank/api-contracts/staff-account";
import type { StaffAccountList } from "@corebank/api-contracts/staff-account";

type Filters = {
  partyId: string;
  status: string;
  q: string;
};

const DEFAULT_FILTERS: Filters = { partyId: "", status: "", q: "" };

type LookupState =
  | { status: "loading" }
  | { status: "ready"; data: StaffAccountList }
  | { status: "error"; message: string };

function formatDate(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

export function StaffAccountWorkspace() {
  const [draft, setDraft] = useState<Filters>(DEFAULT_FILTERS);
  const [applied, setApplied] = useState<Filters>(DEFAULT_FILTERS);
  const [page, setPage] = useState(0);
  const [refreshKey, setRefreshKey] = useState(0);
  const [state, setState] = useState<LookupState>({ status: "loading" });
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [actionReason, setActionReason] = useState("");
  const [actionBusy, setActionBusy] = useState(false);
  const [actionMessage, setActionMessage] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    const params = new URLSearchParams({ page: String(page), size: "20" });
    if (applied.partyId.trim()) params.set("partyId", applied.partyId.trim());
    if (applied.status) params.set("status", applied.status);
    if (applied.q.trim()) params.set("q", applied.q.trim());

    void fetch(`/api/staff/accounts?${params.toString()}`, {
      credentials: "same-origin",
      cache: "no-store",
    })
      .then(async (response) => {
        if (!active) return;
        let payload: unknown = null;
        try {
          payload = (await response.json()) as unknown;
        } catch {
          payload = null;
        }
        if (!active) return;
        if (!response.ok) {
          const code = typeof payload === "object" && payload !== null && "error" in payload
            ? String((payload as { error?: unknown }).error ?? "")
            : undefined;
          setState({ status: "error", message: staffAccountErrorMessage(response.status, code) });
          return;
        }
        const parsed = parseStaffAccountList(payload);
        if (!parsed) {
          setState({ status: "error", message: staffAccountErrorMessage(502, "invalid_response") });
          return;
        }
        setState({ status: "ready", data: parsed });
      })
      .catch(() => {
        if (!active) return;
        setState({ status: "error", message: staffAccountErrorMessage(503, "unavailable") });
      });

    return () => {
      active = false;
    };
  }, [applied, page, refreshKey]);

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSelectedId(null);
    setState({ status: "loading" });
    setPage(0);
    setApplied({ ...draft, partyId: draft.partyId.trim(), q: draft.q.trim() });
    setRefreshKey((value) => value + 1);
  }

  function handleReset() {
    setDraft(DEFAULT_FILTERS);
    setSelectedId(null);
    setState({ status: "loading" });
    setPage(0);
    setApplied(DEFAULT_FILTERS);
    setRefreshKey((value) => value + 1);
  }

  async function copyAccountId(accountId: string) {
    try {
      await navigator.clipboard.writeText(accountId);
      setCopiedId(accountId);
      setTimeout(() => {
        setCopiedId((current) => (current === accountId ? null : current));
      }, 2000);
    } catch {
      // Clipboard may be unavailable.
    }
  }

  async function handleAccountMutation(accountId: string, action: "block" | "unblock") {
    const label = action === "block" ? "KHÓA" : "MỞ KHÓA";
    if (!window.confirm(`Xác nhận ${label} khẩn cấp tài khoản ${accountId}?`)) return;
    setActionBusy(true);
    setActionError(null);
    setActionMessage(null);
    try {
      const response = await fetch(`/api/staff/accounts/${accountId}/${action}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify(actionReason.trim() ? { reason: actionReason.trim() } : {}),
      });
      const payload = (await response.json().catch(() => null)) as { detail?: string } | null;
      if (!response.ok) {
        setActionError(
          response.status === 403
            ? "Thiếu quyền account:manage trên tài khoản này (403)."
            : payload?.detail ?? `Không thể thực hiện ${label.toLowerCase()} tài khoản (${response.status}).`,
        );
        return;
      }
      setActionMessage(`Đã ${label.toLowerCase()} tài khoản thành công.`);
      setActionReason("");
      setRefreshKey((value) => value + 1);
    } finally {
      setActionBusy(false);
    }
  }

  const selected = state.status === "ready" && selectedId
    ? state.data.items.find((item) => item.accountId === selectedId) ?? null
    : null;
  const totalPages = state.status === "ready"
    ? Math.max(1, Math.ceil(state.data.total / state.data.size))
    : 1;

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="admin-account-search-title">
        <div className="panel-heading">
          <h2 id="admin-account-search-title">Tra cứu tài khoản chi nhánh</h2>
          <StatusBadge tone="warning">MASKED · BRANCH-SCOPED</StatusBadge>
        </div>
        <p className="panel-note">
          Chỉ hiển thị số tài khoản đã mask (<code>****XXXX</code>) trong phạm vi chi nhánh được phân quyền.
          Mọi thay đổi trạng thái tài khoản (Khóa / Mở khóa / Đóng) vẫn phải đi qua quy trình Maker–Checker.
        </p>

        <form className="bank-form" onSubmit={handleSearch} noValidate>
          <div className="form-grid">
            <label>
              Party ID (UUID, tùy chọn)
              <input
                autoComplete="off"
                maxLength={36}
                placeholder="c1000000-0000-4000-8000-000000000001"
                value={draft.partyId}
                onChange={(event) =>
                  setDraft((current) => ({ ...current, partyId: event.target.value }))
                }
              />
            </label>
            <label>
              4 số cuối TK hoặc đầu Account UUID
              <input
                autoComplete="off"
                maxLength={64}
                placeholder="Ví dụ: 0001 hoặc a1b2c3d4…"
                value={draft.q}
                onChange={(event) => setDraft((current) => ({ ...current, q: event.target.value }))}
              />
            </label>
            <label>
              Trạng thái tài khoản
              <select
                value={draft.status}
                onChange={(event) =>
                  setDraft((current) => ({ ...current, status: event.target.value }))
                }
              >
                <option value="">Tất cả trạng thái</option>
                {STAFF_ACCOUNT_STATUSES.map((status) => (
                  <option key={status} value={status}>
                    {staffAccountStatusLabel(status)} ({status})
                  </option>
                ))}
              </select>
            </label>
          </div>
          <div className="form-actions">
            <button className="bank-button" disabled={state.status === "loading"} type="submit">
              {state.status === "loading" ? "Đang tra cứu…" : "Tra cứu tài khoản"}
            </button>
            <button
              className="bank-button secondary"
              disabled={state.status === "loading"}
              onClick={handleReset}
              type="button"
            >
              Xóa bộ lọc
            </button>
          </div>
        </form>
      </section>

      <section className="bank-panel" aria-labelledby="admin-account-results-title">
        <div className="panel-heading">
          <h2 id="admin-account-results-title">Danh sách tài khoản</h2>
          {state.status === "ready" ? (
            <span className="muted-note">
              Chi nhánh: <code>{state.data.branchId}</code> · Tổng: <strong>{state.data.total}</strong>
            </span>
          ) : null}
        </div>

        {state.status === "loading" ? (
          <div className="state-box" role="status">Đang tải danh sách tài khoản…</div>
        ) : null}

        {state.status === "error" ? (
          <div className="state-box" role="alert">
            <strong>Không thể tra cứu tài khoản</strong>
            <p>{state.message}</p>
            <div className="form-actions" style={{ padding: "12px 0 0" }}>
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
            </div>
          </div>
        ) : null}

        {state.status === "ready" ? (
          <>
            {state.data.items.length === 0 ? (
              <div className="state-box">
                Không tìm thấy tài khoản nào phù hợp trong phạm vi chi nhánh hiện tại.
              </div>
            ) : (
              <div className="data-table-scroll">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Số tài khoản</th>
                      <th>Mã TK (UUID)</th>
                      <th>Party ID</th>
                      <th>Loại / Tiền tệ</th>
                      <th>Trạng thái</th>
                      <th>Cập nhật</th>
                      <th>Thao tác</th>
                    </tr>
                  </thead>
                  <tbody>
                    {state.data.items.map((item) => (
                      <tr key={item.accountId}>
                        <td><strong><code>{item.maskedAccountNumber}</code></strong></td>
                        <td>
                          <code>{item.accountId.slice(0, 8)}…</code>{" "}
                          <button
                            className="link-button"
                            onClick={() => void copyAccountId(item.accountId)}
                            type="button"
                          >
                            {copiedId === item.accountId ? "Đã chép" : "Chép"}
                          </button>
                        </td>
                        <td><code>{item.partyId.slice(0, 8)}…</code></td>
                        <td>{item.accountType} · {item.currency}</td>
                        <td>
                          <StatusBadge tone={staffAccountStatusTone(item.status)}>
                            {staffAccountStatusLabel(item.status)}
                          </StatusBadge>
                        </td>
                        <td>{formatDate(item.updatedAt)}</td>
                        <td>
                          <button
                            className="link-button"
                            onClick={() =>
                              setSelectedId((current) =>
                                current === item.accountId ? null : item.accountId,
                              )
                            }
                            type="button"
                          >
                            {selectedId === item.accountId ? "Ẩn" : "Chi tiết"}
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            <div className="pagination-row">
              <span className="muted-note">
                Trang {state.data.page + 1} / {totalPages} · Tổng {state.data.total} tài khoản
              </span>
              <div className="inline-actions">
                <button
                  className="bank-button secondary"
                  disabled={state.data.page <= 0}
                  onClick={() => {
                    setState({ status: "loading" });
                    setPage((value) => Math.max(0, value - 1));
                  }}
                  type="button"
                >
                  Trang trước
                </button>
                <button
                  className="bank-button secondary"
                  disabled={(state.data.page + 1) * state.data.size >= state.data.total}
                  onClick={() => {
                    setState({ status: "loading" });
                    setPage((value) => value + 1);
                  }}
                  type="button"
                >
                  Trang sau
                </button>
              </div>
            </div>
          </>
        ) : null}
      </section>

      {selected ? (
        <section className="bank-panel" aria-labelledby="admin-account-detail-title">
          <div className="panel-heading">
            <h2 id="admin-account-detail-title">Chi tiết tài khoản</h2>
            <StatusBadge tone={staffAccountStatusTone(selected.status)}>
              {selected.status}
            </StatusBadge>
          </div>
          <div className="form-grid" style={{ padding: "0 22px 18px" }}>
            <div>
              <p className="muted-note">Số tài khoản (masked)</p>
              <strong><code>{selected.maskedAccountNumber}</code></strong>
            </div>
            <div>
              <p className="muted-note">Account ID (UUID)</p>
              <p>
                <code>{selected.accountId}</code>{" "}
                <button
                  className="link-button"
                  onClick={() => void copyAccountId(selected.accountId)}
                  type="button"
                >
                  {copiedId === selected.accountId ? "Đã chép" : "Sao chép"}
                </button>
              </p>
            </div>
            <div>
              <p className="muted-note">Party ID</p>
              <code>{selected.partyId}</code>
            </div>
            <div>
              <p className="muted-note">Chi nhánh mở</p>
              <code>{selected.branchId ?? "Tài khoản khởi tạo / seed"}</code>
            </div>
            <div>
              <p className="muted-note">Ngày tạo</p>
              <span>{formatDate(selected.createdAt)}</span>
            </div>
            <div>
              <p className="muted-note">Cập nhật lần cuối</p>
              <span>{formatDate(selected.updatedAt)}</span>
            </div>
          </div>
          <div style={{ padding: "0 22px 16px", display: "grid", gap: 10 }}>
            <label>
              Lý do khóa/mở khóa khẩn cấp (<code>account:manage</code>)
              <input
                maxLength={255}
                value={actionReason}
                onChange={(event) => setActionReason(event.target.value)}
                placeholder="Nhập lý do (tùy chọn nhưng khuyến nghị cho audit)"
              />
            </label>
            {actionError ? <p className="field-error" style={{ margin: 0 }} role="alert">{actionError}</p> : null}
            {actionMessage ? <p style={{ margin: 0, fontWeight: 600 }} role="status">{actionMessage}</p> : null}
          </div>
          <div className="form-actions" style={{ padding: "0 22px 20px", flexWrap: "wrap" }}>
            {selected.status === "ACTIVE" ? (
              <button
                className="bank-button"
                disabled={actionBusy}
                onClick={() => void handleAccountMutation(selected.accountId, "block")}
                type="button"
              >
                Khóa khẩn cấp
              </button>
            ) : null}
            {selected.status === "BLOCKED" ? (
              <button
                className="bank-button"
                disabled={actionBusy}
                onClick={() => void handleAccountMutation(selected.accountId, "unblock")}
                type="button"
              >
                Mở khóa khẩn cấp
              </button>
            ) : null}
            <Link className="bank-button secondary" href="/accounts/lifecycle-approvals">
              Duyệt vòng đời TK
            </Link>
            <Link className="bank-button secondary" href="/accounts/approvals">
              Duyệt mở TK
            </Link>
            <Link className="bank-button secondary" href="/audit">
              Tra cứu Audit
            </Link>
          </div>
        </section>
      ) : null}
    </div>
  );
}
