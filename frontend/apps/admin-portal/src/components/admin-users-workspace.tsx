"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  adminUserErrorMessage,
  IDENTITY_STATUSES,
  parseAdminUserDirectory,
} from "@corebank/api-contracts/identity-directory";
import type { AdminUserDirectory } from "@corebank/api-contracts/identity-directory";

type Filters = {
  userId: string;
  status: string;
};

const DEFAULT_FILTERS: Filters = { userId: "", status: "" };
const PAGE_SIZE = 20;

type DirectoryState =
  | { status: "loading" }
  | { status: "ready"; data: AdminUserDirectory }
  | { status: "error"; message: string };

export function AdminUsersWorkspace() {
  const [draft, setDraft] = useState<Filters>(DEFAULT_FILTERS);
  const [applied, setApplied] = useState<Filters>(DEFAULT_FILTERS);
  const [offset, setOffset] = useState(0);
  const [refreshKey, setRefreshKey] = useState(0);
  const [state, setState] = useState<DirectoryState>({ status: "loading" });
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [busyUserId, setBusyUserId] = useState<string | null>(null);
  const [lifecycleNotice, setLifecycleNotice] = useState<string | null>(null);
  const [lifecycleError, setLifecycleError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    const params = new URLSearchParams({ offset: String(offset), limit: String(PAGE_SIZE) });
    if (applied.userId.trim()) params.set("userId", applied.userId.trim());
    if (applied.status) params.set("status", applied.status);

    void fetch(`/api/users?${params.toString()}`, {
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
          setState({ status: "error", message: adminUserErrorMessage(response.status, code) });
          return;
        }
        const parsed = parseAdminUserDirectory(payload);
        if (!parsed) {
          setState({ status: "error", message: adminUserErrorMessage(502, "invalid_response") });
          return;
        }
        setState({ status: "ready", data: parsed });
      })
      .catch(() => {
        if (!active) return;
        setState({ status: "error", message: adminUserErrorMessage(503, "unavailable") });
      });

    return () => {
      active = false;
    };
  }, [applied, offset, refreshKey]);

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setState({ status: "loading" });
    setOffset(0);
    setApplied({ userId: draft.userId.trim(), status: draft.status });
    setRefreshKey((value) => value + 1);
  }

  function handleReset() {
    setDraft(DEFAULT_FILTERS);
    setState({ status: "loading" });
    setOffset(0);
    setApplied(DEFAULT_FILTERS);
    setRefreshKey((value) => value + 1);
  }

  async function copyUserId(userId: string) {
    try {
      await navigator.clipboard.writeText(userId);
      setCopiedId(userId);
      setTimeout(() => {
        setCopiedId((current) => (current === userId ? null : current));
      }, 2000);
    } catch {
      // Clipboard may be unavailable.
    }
  }

  async function changeLifecycle(userId: string, action: "DISABLE" | "LOCK" | "UNLOCK") {
    if (busyUserId) return;
    setBusyUserId(userId);
    setLifecycleNotice(null);
    setLifecycleError(null);
    try {
      const response = await fetch(`/api/users/${userId}/lifecycle`, {
        method: "POST",
        credentials: "same-origin",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action }),
      });
      if (!response.ok) {
        setLifecycleError(
          response.status === 403
            ? "Tài khoản hiện tại không có quyền quản lý vòng đời Identity."
            : "Không thể thay đổi trạng thái người dùng.",
        );
        return;
      }
      setLifecycleNotice(`Đã ${action === "UNLOCK" ? "mở khóa" : action === "LOCK" ? "khóa" : "vô hiệu hóa"} user ${userId.slice(0, 8)}…`);
      setRefreshKey((value) => value + 1);
    } finally {
      setBusyUserId(null);
    }
  }

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="admin-users-search-title">
        <div className="panel-heading">
          <h2 id="admin-users-search-title">Tra cứu danh bạ Identity</h2>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
            <Link className="bank-button secondary" href="/user-provisioning">
              Duyệt user
            </Link>
            <Link className="bank-button secondary" href="/user-provisioning/operations">
              Vận hành IAM
            </Link>
            <Link className="bank-button secondary" href="/roles">
              Roles & permissions
            </Link>
          </div>
        </div>
        <p className="panel-note">
          Chỉ hiển thị <code>userId</code>, trạng thái Identity, <code>partyId</code> liên kết và các role assignments
          từ <code>identity-service</code>. Không lộ issuer/subject hay thông tin xác thực nhạy cảm.
        </p>

        <form className="bank-form" onSubmit={handleSearch} noValidate>
          <div className="form-grid">
            <label>
              User ID (UUID, tùy chọn)
              <input
                autoComplete="off"
                maxLength={36}
                placeholder="Lọc chính xác theo Identity userId"
                value={draft.userId}
                onChange={(event) =>
                  setDraft((current) => ({ ...current, userId: event.target.value }))
                }
              />
            </label>
            <label>
              Trạng thái Identity
              <select
                value={draft.status}
                onChange={(event) =>
                  setDraft((current) => ({ ...current, status: event.target.value }))
                }
              >
                <option value="">Tất cả trạng thái</option>
                {IDENTITY_STATUSES.map((status) => (
                  <option key={status} value={status}>{status}</option>
                ))}
              </select>
            </label>
          </div>
          <div className="form-actions">
            <button className="bank-button" disabled={state.status === "loading"} type="submit">
              Tìm người dùng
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

      <section className="bank-panel" aria-labelledby="admin-users-results-title">
        <div className="panel-heading">
          <h2 id="admin-users-results-title">Danh sách người dùng</h2>
          {state.status === "ready" ? (
            <span className="muted-note">Tổng: <strong>{state.data.total}</strong></span>
          ) : null}
        </div>
        {lifecycleError ? <div className="state-box" role="alert"><p className="field-error" style={{ margin: 0 }}>{lifecycleError}</p></div> : null}
        {lifecycleNotice ? <div className="state-box" role="status"><strong>{lifecycleNotice}</strong></div> : null}

        {state.status === "loading" ? (
          <div className="state-box" role="status">Đang tải danh bạ người dùng…</div>
        ) : null}

        {state.status === "error" ? (
          <div className="state-box" role="alert">
            <strong>Không thể tải danh bạ người dùng</strong>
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
            {state.data.users.length === 0 ? (
              <div className="state-box">Không tìm thấy người dùng nào phù hợp.</div>
            ) : (
              <div className="data-table-scroll">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>User ID</th>
                      <th>Trạng thái</th>
                      <th>Party ID</th>
                      <th>Role Assignments</th>
                      <th>Vòng đời</th>
                    </tr>
                  </thead>
                  <tbody>
                    {state.data.users.map((user) => (
                      <tr key={user.userId}>
                        <td>
                          <code>{user.userId.slice(0, 8)}…</code>{" "}
                          <button
                            className="link-button"
                            onClick={() => void copyUserId(user.userId)}
                            type="button"
                          >
                            {copiedId === user.userId ? "Đã chép" : "Chép"}
                          </button>
                        </td>
                        <td>
                          <StatusBadge tone={user.status === "ACTIVE" ? "success" : "danger"}>
                            {user.status}
                          </StatusBadge>
                        </td>
                        <td><code>{user.partyId ?? "—"}</code></td>
                        <td>
                          {user.assignments.length === 0 ? (
                            <span className="muted-note">Chưa có role</span>
                          ) : (
                            <div style={{ display: "grid", gap: 4 }}>
                              {user.assignments.map((assignment, idx) => (
                                <div key={`${assignment.roleCode}-${assignment.scopeId}-${idx}`}>
                                  <strong>{assignment.roleCode}</strong> v{assignment.roleVersion} ·{" "}
                                  <span>{assignment.scopeType}</span>{" "}
                                  <code>{assignment.scopeId.slice(0, 8)}…</code>{" "}
                                  <StatusBadge tone={assignment.status === "ACTIVE" ? "success" : "neutral"}>
                                    {assignment.status}
                                  </StatusBadge>
                                </div>
                              ))}
                            </div>
                          )}
                        </td>
                        <td>
                          <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                            {user.status !== "DISABLED" ? (
                              <button className="link-button" type="button" disabled={busyUserId === user.userId} onClick={() => void changeLifecycle(user.userId, "DISABLE")}>Disable</button>
                            ) : null}
                            {user.status !== "LOCKED" ? (
                              <button className="link-button" type="button" disabled={busyUserId === user.userId} onClick={() => void changeLifecycle(user.userId, "LOCK")}>Lock</button>
                            ) : null}
                            {user.status !== "ACTIVE" ? (
                              <button className="link-button" type="button" disabled={busyUserId === user.userId} onClick={() => void changeLifecycle(user.userId, "UNLOCK")}>Unlock</button>
                            ) : null}
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            <div className="pagination-row">
              <span className="muted-note">
                Hiển thị {state.data.users.length} / {state.data.total} (offset {state.data.offset})
              </span>
              <div className="inline-actions">
                <button
                  className="bank-button secondary"
                  disabled={state.data.offset <= 0}
                  onClick={() => {
                    setState({ status: "loading" });
                    setOffset((value) => Math.max(0, value - PAGE_SIZE));
                  }}
                  type="button"
                >
                  Trang trước
                </button>
                <button
                  className="bank-button secondary"
                  disabled={state.data.offset + state.data.limit >= state.data.total}
                  onClick={() => {
                    setState({ status: "loading" });
                    setOffset((value) => value + PAGE_SIZE);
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
