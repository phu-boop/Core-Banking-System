"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  isUuid,
  parseProvisioningListResponse,
  provisioningRequestTypeLabel,
  provisioningStatusLabel,
  provisioningStatusTone,
  requestProvisioningBff,
} from "@corebank/api-contracts/user-provisioning";
import type { ProvisioningList } from "@corebank/api-contracts/user-provisioning";
import { ProvisioningErrorNotice, type ProvisioningErrorState } from "./provisioning-error-notice";
import { toastForError } from "@/lib/api-error";

const STATUS_FILTERS = [
  "PENDING_APPROVAL",
  "APPROVED",
  "PARTIAL",
  "READY_TO_ACTIVATE",
  "COMPLETED",
  "REJECTED",
  "CANCELLED",
] as const;

type ListState =
  | { status: "loading" }
  | { status: "ready"; branchId: string | null; list: ProvisioningList }
  | { status: "error"; error: ProvisioningErrorState };

function formatDate(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

export function ProvisioningRequestListPanel({
  title,
  description,
  initialStatus = "",
  emptyMessage = "Không có yêu cầu nào trong phạm vi chi nhánh.",
}: {
  title: string;
  description?: string;
  initialStatus?: string;
  emptyMessage?: string;
}) {
  const [statusFilter, setStatusFilter] = useState(initialStatus);
  const [page, setPage] = useState(0);
  const [refreshKey, setRefreshKey] = useState(0);
  const [state, setState] = useState<ListState>({ status: "loading" });

  useEffect(() => {
    let active = true;
    const query = new URLSearchParams({ page: String(page), size: "20" });
    if (statusFilter) query.set("status", statusFilter);
    void requestProvisioningBff(`/api/user-provisioning/requests?${query.toString()}`)
      .then((result) => {
        if (!active) return;
        if (!result.ok) {
          toastForError(result.error, undefined, {});
          setState({
            status: "error",
            error: {
              status: result.status,
              error: result.error,
              ...(result.code ? { code: result.code } : {}),
            },
          });
          return;
        }
        const list = parseProvisioningListResponse(result.payload);
        if (!list) {
          toastForError("invalid_response", undefined, {});
          setState({ status: "error", error: { status: 502, error: "invalid_response" } });
          return;
        }
        const rawBranch = (result.payload as { branchId?: unknown } | null)?.branchId;
        setState({
          status: "ready",
          branchId: isUuid(rawBranch) ? rawBranch : null,
          list,
        });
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
  }, [page, statusFilter, refreshKey]);

  const totalPages = state.status === "ready"
    ? Math.max(1, Math.ceil(state.list.total / state.list.size))
    : 1;

  return (
    <section className="bank-panel" aria-labelledby="admin-request-list-title">
      <div className="panel-heading">
        <div>
          <h2 id="admin-request-list-title">{title}</h2>
          {description ? <p className="muted-note">{description}</p> : null}
        </div>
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
      <div className="filter-bar">
        <label>
          Lọc trạng thái
          <select
            value={statusFilter}
            onChange={(event) => {
              setState({ status: "loading" });
              setStatusFilter(event.target.value);
              setPage(0);
            }}
          >
            <option value="">Tất cả trạng thái</option>
            {STATUS_FILTERS.map((status) => (
              <option key={status} value={status}>
                {provisioningStatusLabel(status)} ({status})
              </option>
            ))}
          </select>
        </label>
        {state.status === "ready" && state.branchId ? (
          <p className="muted-note">
            Chi nhánh BFF: <code>{state.branchId}</code>
          </p>
        ) : null}
      </div>

      {state.status === "loading" ? (
        <div className="state-box" role="status">Đang tải danh sách yêu cầu…</div>
      ) : null}
      {state.status === "error" ? (
        <div>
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
          </div>
        </div>
      ) : null}
      {state.status === "ready" ? (
        <>
          {state.list.items.length === 0 ? (
            <div className="state-box">{emptyMessage}</div>
          ) : (
            <div className="data-table-scroll">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Mã yêu cầu</th>
                    <th>Loại</th>
                    <th>Trạng thái</th>
                    <th>Username</th>
                    <th>Email</th>
                    <th>Ngày tạo</th>
                  </tr>
                </thead>
                <tbody>
                  {state.list.items.map((item) => (
                    <tr key={item.requestId}>
                      <td>
                        <Link className="link-button" href={`/user-provisioning/${item.requestId}`}>
                          <code>{item.requestId.slice(0, 8)}…</code>
                        </Link>
                      </td>
                      <td>{provisioningRequestTypeLabel(item.requestType)}</td>
                      <td>
                        <StatusBadge tone={provisioningStatusTone(item.status)}>
                          {provisioningStatusLabel(item.status)}
                        </StatusBadge>
                      </td>
                      <td>{item.username}</td>
                      <td>{item.email}</td>
                      <td>{formatDate(item.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <div className="pagination-row">
            <span className="muted-note">
              Trang {state.list.page + 1} / {totalPages} · Tổng {state.list.total} yêu cầu
            </span>
            <div className="inline-actions">
              <button
                className="bank-button secondary"
                disabled={state.list.page <= 0}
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
                disabled={(state.list.page + 1) * state.list.size >= state.list.total}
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
  );
}
