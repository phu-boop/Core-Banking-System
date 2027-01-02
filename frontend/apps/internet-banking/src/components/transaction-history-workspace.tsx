"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { formatVnd, parseAccounts } from "@corebank/api-contracts";
import type { AccountSummary } from "@corebank/api-contracts";
import {
  parseRetailHistoryPage,
  RETAIL_HISTORY_STATUSES,
  retailHistoryStatusLabel,
  retailHistoryStatusTone,
} from "@corebank/api-contracts/retail-history";
import type { RetailHistoryPage } from "@corebank/api-contracts/retail-history";
import { StatusBadge } from "@corebank/ui/status-badge";

type Filters = {
  accountId: string;
  status: string;
  fromDate: string;
  toDate: string;
};

const DEFAULT_FILTERS: Filters = {
  accountId: "",
  status: "",
  fromDate: "",
  toDate: "",
};

type HistoryState =
  | { status: "loading" }
  | { status: "ready"; data: RetailHistoryPage }
  | { status: "error"; message: string };

function formatDateTime(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

function escapeCsvCell(raw: string): string {
  const neutralized = /^[=+\-@\t\r]/.test(raw) ? `'${raw}` : raw;
  return `"${neutralized.replaceAll('"', '""')}"`;
}

function accountLabel(accountId: string, accountMap: Map<string, AccountSummary>): string {
  const matched = accountMap.get(accountId);
  if (matched) return `${matched.maskedAccountNumber} (${matched.accountType})`;
  return `${accountId.slice(0, 8)}…`;
}

function toHistoryErrorMessage(status: number, error?: string): string {
  if (status === 401 || error === "unauthorized") {
    return "Phiên đăng nhập hết hạn (401). Vui lòng đăng nhập lại.";
  }
  if (status === 403 || error === "forbidden") {
    return "Tài khoản chưa có quyền xem lịch sử giao dịch (403).";
  }
  if (status === 400 || error === "validation_failed") {
    return "Bộ lọc ngày hoặc trạng thái không hợp lệ.";
  }
  if (status === 502 || error === "invalid_response") {
    return "Phản hồi lịch sử từ Transfer Service không hợp lệ (502).";
  }
  return "Tạm thời không kết nối được Transfer Service (503). Vui lòng thử lại sau.";
}

export function TransactionHistoryWorkspace() {
  const [accounts, setAccounts] = useState<AccountSummary[]>([]);
  const [draft, setDraft] = useState<Filters>(DEFAULT_FILTERS);
  const [applied, setApplied] = useState<Filters>(DEFAULT_FILTERS);
  const [page, setPage] = useState(0);
  const [refreshKey, setRefreshKey] = useState(0);
  const [filterError, setFilterError] = useState<string | null>(null);
  const [state, setState] = useState<HistoryState>({ status: "loading" });

  useEffect(() => {
    let active = true;
    void fetch("/api/accounts", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active || !response.ok) return;
        const payload = (await response.json()) as unknown;
        const parsed = parseAccounts(payload);
        if (active && parsed) setAccounts(parsed);
      })
      .catch(() => {
        // Account labels fall back to shortened UUIDs if account lookup is temporarily unavailable.
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    let active = true;
    const params = new URLSearchParams({ page: String(page), size: "20" });
    if (applied.accountId) params.set("accountId", applied.accountId);
    if (applied.status) params.set("status", applied.status);
    if (applied.fromDate) params.set("from", `${applied.fromDate}T00:00:00.000Z`);
    if (applied.toDate) params.set("to", `${applied.toDate}T23:59:59.999Z`);

    void fetch(`/api/transfers/internal?${params.toString()}`, {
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
          setState({ status: "error", message: toHistoryErrorMessage(response.status, code) });
          return;
        }
        const parsed = parseRetailHistoryPage(payload);
        if (!parsed) {
          setState({ status: "error", message: toHistoryErrorMessage(502, "invalid_response") });
          return;
        }
        setState({ status: "ready", data: parsed });
      })
      .catch(() => {
        if (!active) return;
        setState({ status: "error", message: toHistoryErrorMessage(503, "unavailable") });
      });

    return () => {
      active = false;
    };
  }, [applied, page, refreshKey]);

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (draft.fromDate && draft.toDate && draft.fromDate > draft.toDate) {
      setFilterError("Ngày bắt đầu không được lớn hơn ngày kết thúc.");
      return;
    }
    setFilterError(null);
    setState({ status: "loading" });
    setPage(0);
    setApplied({ ...draft });
    setRefreshKey((value) => value + 1);
  }

  function handleReset() {
    setDraft(DEFAULT_FILTERS);
    setFilterError(null);
    setState({ status: "loading" });
    setPage(0);
    setApplied(DEFAULT_FILTERS);
    setRefreshKey((value) => value + 1);
  }

  const accountMap = new Map(accounts.map((account) => [account.accountId, account]));

  function handleExportCsv() {
    if (state.status !== "ready" || state.data.items.length === 0) return;
    const header = [
      "Transfer ID",
      "Thời gian",
      "Tài khoản nguồn",
      "Tài khoản đích",
      "Số tiền (VND)",
      "Trạng thái",
      "Mã lỗi",
    ];
    const rows = state.data.items.map((item) => [
      item.transferId,
      item.createdAt,
      accountLabel(item.sourceAccountId, accountMap),
      accountLabel(item.destinationAccountId, accountMap),
      String(item.amount),
      item.status,
      item.failureCode ?? "",
    ]);
    const csv = `\uFEFF${[header, ...rows].map((row) => row.map((cell) => escapeCsvCell(String(cell))).join(",")).join("\n")}`;
    const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `sao-ke-chuyen-tien-${new Date().toISOString().slice(0, 10)}.csv`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
  }
  const totalPages = state.status === "ready"
    ? Math.max(1, Math.ceil(state.data.total / state.data.size))
    : 1;

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="history-filter-title">
        <div className="panel-heading">
          <h2 id="history-filter-title">Bộ lọc giao dịch</h2>
          <StatusBadge tone="success">OWNER-SCOPED</StatusBadge>
        </div>
        <p className="panel-note">
          Chỉ hiển thị các giao dịch chuyển tiền nội bộ do chính tài khoản của bạn khởi tạo từ{" "}
          <code>transfer-service</code>. Trạng thái <strong>Chưa rõ</strong> nghĩa là giao dịch đang chờ đối soát —
          vui lòng không thực hiện chuyển lại thủ công.
        </p>

        <form className="bank-form" onSubmit={handleSearch} noValidate>
          <div className="form-grid">
            <label>
              Tài khoản
              <select
                value={draft.accountId}
                onChange={(event) =>
                  setDraft((current) => ({ ...current, accountId: event.target.value }))
                }
              >
                <option value="">Tất cả tài khoản</option>
                {accounts.map((account) => (
                  <option key={account.accountId} value={account.accountId}>
                    {account.maskedAccountNumber} — {account.accountType} ({account.currency})
                  </option>
                ))}
              </select>
            </label>
            <label>
              Trạng thái
              <select
                value={draft.status}
                onChange={(event) =>
                  setDraft((current) => ({ ...current, status: event.target.value }))
                }
              >
                <option value="">Tất cả trạng thái</option>
                {RETAIL_HISTORY_STATUSES.map((status) => (
                  <option key={status} value={status}>
                    {retailHistoryStatusLabel(status)} ({status})
                  </option>
                ))}
              </select>
            </label>
            <label>
              Từ ngày (UTC)
              <input
                type="date"
                value={draft.fromDate}
                onChange={(event) =>
                  setDraft((current) => ({ ...current, fromDate: event.target.value }))
                }
              />
            </label>
            <label>
              Đến ngày (UTC)
              <input
                type="date"
                value={draft.toDate}
                onChange={(event) =>
                  setDraft((current) => ({ ...current, toDate: event.target.value }))
                }
              />
            </label>
          </div>
          {filterError ? <p className="field-error" role="alert">{filterError}</p> : null}
          <div className="form-actions">
            <button className="bank-button" disabled={state.status === "loading"} type="submit">
              {state.status === "loading" ? "Đang tải…" : "Lọc giao dịch"}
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

      <section className="bank-panel" aria-labelledby="history-results-title">
        <div className="panel-heading">
          <h2 id="history-results-title">Lịch sử chuyển tiền nội bộ</h2>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
            <button
              className="bank-button secondary"
              disabled={state.status !== "ready" || state.data.items.length === 0}
              onClick={handleExportCsv}
              type="button"
            >
              Xuất CSV
            </button>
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
          </div>
        </div>

        {state.status === "loading" ? (
          <div className="state-box" role="status">Đang tải lịch sử giao dịch…</div>
        ) : null}

        {state.status === "error" ? (
          <div className="state-box" role="alert">
            <strong>Không thể tải lịch sử giao dịch</strong>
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
                Chưa có giao dịch chuyển tiền nội bộ nào phù hợp với bộ lọc.
              </div>
            ) : (
              <div className="data-table-scroll">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Thời gian</th>
                      <th>Chiều</th>
                      <th>Tài khoản nguồn</th>
                      <th>Tài khoản đích</th>
                      <th>Số tiền</th>
                      <th>Trạng thái</th>
                      <th>Chi tiết</th>
                    </tr>
                  </thead>
                  <tbody>
                    {state.data.items.map((item) => {
                      const isIncoming = accountMap.has(item.destinationAccountId) && !accountMap.has(item.sourceAccountId);
                      return (
                      <tr key={item.transferId}>
                        <td>{formatDateTime(item.createdAt)}</td>
                        <td>
                          <StatusBadge tone={isIncoming ? "success" : "neutral"}>
                            {isIncoming ? "Tiền vào (+)" : "Tiền ra (-)"}
                          </StatusBadge>
                        </td>
                        <td>{accountLabel(item.sourceAccountId, accountMap)}</td>
                        <td>{accountLabel(item.destinationAccountId, accountMap)}</td>
                        <td><strong>{isIncoming ? "+" : ""}{formatVnd(item.amount)}</strong></td>
                        <td>
                          <StatusBadge tone={retailHistoryStatusTone(item.status)}>
                            {retailHistoryStatusLabel(item.status)}
                          </StatusBadge>
                          {item.failureCode ? (
                            <div className="muted-note" style={{ marginTop: 4 }}>
                              <code>{item.failureCode}</code>
                            </div>
                          ) : null}
                        </td>
                        <td>
                          <Link className="link-button" href={`/transfers/${item.transferId}`}>
                            <code>{item.transferId.slice(0, 8)}…</code>
                          </Link>
                        </td>
                      </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
            <div className="pagination-row">
              <span className="muted-note">
                Trang {state.data.page + 1} / {totalPages} · Tổng {state.data.total} giao dịch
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
    </div>
  );
}
