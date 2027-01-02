"use client";

import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";
import { parseRoleVersionOptions } from "@corebank/api-contracts/user-provisioning";
import type { AssignableRoleVersion } from "@corebank/api-contracts/user-provisioning";
import {
  isRoleUuid,
  parseRoleAssignmentList,
  parseRolePreview,
  parseRoleRequest,
  parseRoleRequestPage,
  ROLE_REQUEST_STATUSES,
  ROLE_SCOPES,
  roleManagementErrorMessage,
  roleRequestStatusLabel,
  roleRequestStatusTone,
  validateRoleCommand,
} from "@corebank/api-contracts/role-management";
import type {
  RoleAssignmentSummary,
  RoleCommandAction,
  RolePreview,
  RoleRequestPage,
  RoleScopeType,
} from "@corebank/api-contracts/role-management";

function formatDate(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

async function readErrorMessage(response: Response): Promise<string> {
  let payload: unknown = null;
  try {
    payload = (await response.json()) as unknown;
  } catch {
    payload = null;
  }
  const error = typeof payload === "object" && payload !== null && "error" in payload
    ? String((payload as { error?: unknown }).error ?? "")
    : undefined;
  const code = typeof payload === "object" && payload !== null && "code" in payload
    ? String((payload as { code?: unknown }).code ?? "")
    : undefined;
  return roleManagementErrorMessage(response.status, error, code);
}

export function RoleManagementWorkspace() {
  const [roleVersions, setRoleVersions] = useState<AssignableRoleVersion[]>([]);
  const [catalogError, setCatalogError] = useState<string | null>(null);

  const [action, setAction] = useState<RoleCommandAction>("ASSIGN_ROLE");
  const [targetUserId, setTargetUserId] = useState("");
  const [roleVersionId, setRoleVersionId] = useState("");
  const [scopeType, setScopeType] = useState<RoleScopeType>("BRANCH");
  const [scopeId, setScopeId] = useState("");
  const [validFrom, setValidFrom] = useState(() => new Date().toISOString().slice(0, 16));
  const [expiresAt, setExpiresAt] = useState("");
  const [assignmentId, setAssignmentId] = useState("");
  const [reason, setReason] = useState("");
  const [ticketReference, setTicketReference] = useState("");

  const [assignments, setAssignments] = useState<RoleAssignmentSummary[]>([]);
  const [preview, setPreview] = useState<RolePreview | null>(null);

  const [statusFilter, setStatusFilter] = useState("");
  const [page, setPage] = useState(0);
  const [refreshKey, setRefreshKey] = useState(0);
  const [requestPage, setRequestPage] = useState<RoleRequestPage | null>(null);
  const [listError, setListError] = useState<string | null>(null);

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const idempotencyRef = useRef<{ fingerprint: string; key: string } | null>(null);

  useEffect(() => {
    let active = true;
    void fetch("/api/roles/catalog", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active) return;
        if (!response.ok) {
          setCatalogError(await readErrorMessage(response));
          return;
        }
        const parsed = parseRoleVersionOptions((await response.json()) as unknown);
        if (active && parsed) setRoleVersions(parsed.items);
      })
      .catch(() => {
        if (active) setCatalogError(roleManagementErrorMessage(503, "unavailable"));
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    let active = true;
    const params = new URLSearchParams({ page: String(page), size: "20" });
    if (statusFilter) params.set("status", statusFilter);
    void fetch(`/api/roles/requests?${params.toString()}`, {
      credentials: "same-origin",
      cache: "no-store",
    })
      .then(async (response) => {
        if (!active) return;
        if (!response.ok) {
          setListError(await readErrorMessage(response));
          setRequestPage(null);
          return;
        }
        const parsed = parseRoleRequestPage((await response.json()) as unknown);
        if (!parsed) {
          setListError(roleManagementErrorMessage(502, "invalid_response"));
          return;
        }
        setListError(null);
        setRequestPage(parsed);
      })
      .catch(() => {
        if (active) setListError(roleManagementErrorMessage(503, "unavailable"));
      });
    return () => {
      active = false;
    };
  }, [page, statusFilter, refreshKey]);

  async function loadUserAssignments() {
    setError(null);
    const trimmed = targetUserId.trim();
    if (!isRoleUuid(trimmed)) {
      setError("Nhập Target User ID (UUID) hợp lệ trước khi tải role đang gán.");
      return;
    }
    setBusy(true);
    try {
      const response = await fetch(`/api/roles/assignments?userId=${encodeURIComponent(trimmed)}`, {
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setError(await readErrorMessage(response));
        return;
      }
      const raw = (await response.json()) as { items?: unknown };
      const parsed = parseRoleAssignmentList(raw.items);
      if (parsed) {
        setAssignments(parsed);
        if (parsed.length > 0 && !assignmentId) setAssignmentId(parsed[0].assignmentId);
      }
    } finally {
      setBusy(false);
    }
  }

  function buildCommand() {
    return validateRoleCommand(
      action === "ASSIGN_ROLE"
        ? {
            action,
            targetUserId: targetUserId.trim(),
            roleVersionId,
            scopeType,
            scopeId: scopeId.trim(),
            validFrom: validFrom ? new Date(validFrom).toISOString() : "",
            expiresAt: expiresAt ? new Date(expiresAt).toISOString() : undefined,
            reason,
            ticketReference,
          }
        : {
            action,
            targetUserId: targetUserId.trim(),
            assignmentId: assignmentId.trim(),
            reason,
            ticketReference,
          },
    );
  }

  async function handleDryRun() {
    setError(null);
    setNotice(null);
    setPreview(null);
    const command = buildCommand();
    if (!command) {
      setError("Dữ liệu chưa hợp lệ. Kiểm tra UUID, role version, thời hạn, lý do và ticket.");
      return;
    }
    setBusy(true);
    try {
      const response = await fetch("/api/roles/dry-run", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify(command),
      });
      if (!response.ok) {
        setError(await readErrorMessage(response));
        return;
      }
      const parsed = parseRolePreview((await response.json()) as unknown);
      if (!parsed) {
        setError(roleManagementErrorMessage(502, "invalid_response"));
        return;
      }
      setPreview(parsed);
    } finally {
      setBusy(false);
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setNotice(null);
    const command = buildCommand();
    if (!command) {
      setError("Dữ liệu chưa hợp lệ. Kiểm tra UUID, role version, thời hạn, lý do và ticket.");
      return;
    }
    const fingerprint = JSON.stringify(command);
    if (idempotencyRef.current?.fingerprint !== fingerprint) {
      idempotencyRef.current = { fingerprint, key: `role-${crypto.randomUUID()}` };
    }
    setBusy(true);
    try {
      const response = await fetch("/api/roles/requests", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "Idempotency-Key": idempotencyRef.current.key,
        },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify(command),
      });
      if (!response.ok) {
        setError(await readErrorMessage(response));
        return;
      }
      const created = parseRoleRequest((await response.json()) as unknown);
      if (!created) {
        setError(roleManagementErrorMessage(502, "invalid_response"));
        return;
      }
      idempotencyRef.current = null;
      setPreview(null);
      setReason("");
      setTicketReference("");
      setNotice(`Đã lập yêu cầu ${created.action} (${created.requestId}) ở trạng thái ${created.status}.`);
      setPage(0);
      setRefreshKey((value) => value + 1);
    } finally {
      setBusy(false);
    }
  }

  async function handleWorkflow(
    requestId: string,
    payloadHash: string,
    step: "approve" | "apply",
  ) {
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const response = await fetch(`/api/roles/requests/${requestId}/${step}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify({ payloadHash }),
      });
      if (!response.ok) {
        setError(await readErrorMessage(response));
        return;
      }
      const updated = parseRoleRequest((await response.json()) as unknown);
      if (!updated) {
        setError(roleManagementErrorMessage(502, "invalid_response"));
        return;
      }
      setNotice(
        step === "approve"
          ? `Đã phê duyệt yêu cầu ${updated.requestId}. Chuyển sang người có role operator khác để apply.`
          : `Đã áp dụng yêu cầu ${updated.requestId} (trạng thái: ${updated.status}).`,
      );
      setRefreshKey((value) => value + 1);
    } finally {
      setBusy(false);
    }
  }

  const totalPages = requestPage ? Math.max(1, Math.ceil(requestPage.total / requestPage.size)) : 1;

  return (
    <div className="provisioning-stack">
      {error ? (
        <section className="bank-panel" role="alert">
          <div className="state-box">
            <p className="field-error" style={{ margin: 0 }}>{error}</p>
          </div>
        </section>
      ) : null}
      {notice ? (
        <section className="bank-panel" role="status">
          <div className="state-box"><strong>{notice}</strong></div>
        </section>
      ) : null}

      <section className="bank-panel" aria-labelledby="role-catalog-title">
        <div className="panel-heading">
          <h2 id="role-catalog-title">Danh mục Role Version khả dụng (PUBLISHED)</h2>
          <StatusBadge tone="success">{`${roleVersions.length} VERSIONS`}</StatusBadge>
        </div>
        {catalogError ? (
          <div className="state-box" role="alert">{catalogError}</div>
        ) : roleVersions.length === 0 ? (
          <div className="state-box">Chưa có role version PUBLISHED nào có đủ quyền ACTIVE.</div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Role Code</th>
                  <th>Phiên bản</th>
                  <th>Tên hiển thị</th>
                  <th>Nhóm</th>
                  <th>Role Version ID</th>
                </tr>
              </thead>
              <tbody>
                {roleVersions.map((rv) => (
                  <tr key={rv.roleVersionId}>
                    <td><strong>{rv.roleCode}</strong></td>
                    <td>v{rv.version}</td>
                    <td>{rv.displayName}</td>
                    <td>{rv.category}</td>
                    <td><code>{rv.roleVersionId}</code></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <section className="bank-panel" aria-labelledby="role-submit-title">
        <div className="panel-heading">
          <h2 id="role-submit-title">Lập yêu cầu Gán / Thu hồi Role</h2>
          <StatusBadge tone="warning">MAKER–CHECKER</StatusBadge>
        </div>
        <p className="panel-note">
          Bắt buộc đi qua 3 bước độc lập: <strong>Operator lập yêu cầu</strong> → <strong>Approver khác phê duyệt</strong>{" "}
          → <strong>Operator khác áp dụng (apply)</strong>. Mọi thay đổi đều ghi audit before/after bất biến.
        </p>

        <form className="bank-form" onSubmit={(event) => void handleSubmit(event)} noValidate>
          <div className="form-grid">
            <label>
              Hành động
              <select
                value={action}
                onChange={(event) => {
                  setAction(event.target.value as RoleCommandAction);
                  setPreview(null);
                }}
              >
                <option value="ASSIGN_ROLE">Gán role (ASSIGN_ROLE)</option>
                <option value="REVOKE_ASSIGNMENT">Thu hồi assignment (REVOKE_ASSIGNMENT)</option>
              </select>
            </label>
            <label>
              Target User ID (Identity UUID) <span aria-hidden="true">*</span>
              <input
                maxLength={36}
                placeholder="UUID người dùng đích"
                value={targetUserId}
                onChange={(event) => setTargetUserId(event.target.value)}
                required
              />
            </label>

            {action === "ASSIGN_ROLE" ? (
              <>
                <label className="full-row">
                  Role version (PUBLISHED) <span aria-hidden="true">*</span>
                  <select
                    value={roleVersionId}
                    onChange={(event) => setRoleVersionId(event.target.value)}
                    required
                  >
                    <option value="">— Chọn role version —</option>
                    {roleVersions.map((rv) => (
                      <option key={rv.roleVersionId} value={rv.roleVersionId}>
                        {rv.roleCode} v{rv.version} — {rv.displayName} ({rv.category})
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  Loại phạm vi (Scope Type)
                  <select
                    value={scopeType}
                    onChange={(event) => setScopeType(event.target.value as RoleScopeType)}
                  >
                    {ROLE_SCOPES.map((scope) => (
                      <option key={scope} value={scope}>{scope}</option>
                    ))}
                  </select>
                </label>
                <label>
                  Scope ID (UUID) <span aria-hidden="true">*</span>
                  <input
                    maxLength={36}
                    placeholder="branchId / accountId / partyId (nếu SELF)"
                    value={scopeId}
                    onChange={(event) => setScopeId(event.target.value)}
                    required
                  />
                </label>
                <label>
                  Hiệu lực từ <span aria-hidden="true">*</span>
                  <input
                    type="datetime-local"
                    value={validFrom}
                    onChange={(event) => setValidFrom(event.target.value)}
                    required
                  />
                </label>
                <label>
                  Hết hạn (tùy chọn)
                  <input
                    type="datetime-local"
                    value={expiresAt}
                    onChange={(event) => setExpiresAt(event.target.value)}
                  />
                </label>
              </>
            ) : (
              <div className="full-row" style={{ display: "grid", gap: 8 }}>
                <div style={{ display: "flex", gap: 8, alignItems: "end", flexWrap: "wrap" }}>
                  <label style={{ flex: "1 1 320px" }}>
                    Assignment đang hoạt động cần thu hồi <span aria-hidden="true">*</span>
                    <input
                      maxLength={36}
                      placeholder="Bấm 'Tải role đang gán' hoặc nhập assignment UUID"
                      value={assignmentId}
                      onChange={(event) => setAssignmentId(event.target.value)}
                      required
                    />
                  </label>
                  <button
                    className="bank-button secondary"
                    disabled={busy}
                    onClick={() => void loadUserAssignments()}
                    type="button"
                  >
                    Tải role đang gán
                  </button>
                </div>
                {assignments.length > 0 ? (
                  <div style={{ display: "grid", gap: 4 }}>
                    {assignments.map((item) => (
                      <button
                        key={item.assignmentId}
                        className="link-button"
                        onClick={() => setAssignmentId(item.assignmentId)}
                        style={{ textAlign: "left" }}
                        type="button"
                      >
                        <strong>{item.roleCode} v{item.version}</strong> ({item.scopeType}:{" "}
                        <code>{item.scopeId.slice(0, 8)}…</code>) — <code>{item.assignmentId}</code>
                      </button>
                    ))}
                  </div>
                ) : null}
              </div>
            )}

            <label>
              Ticket Reference <span aria-hidden="true">*</span>
              <input
                maxLength={128}
                placeholder="vd: IAM-2027-001"
                value={ticketReference}
                onChange={(event) => setTicketReference(event.target.value)}
                required
              />
            </label>
            <label>
              Lý do vận hành <span aria-hidden="true">*</span>
              <input
                maxLength={1024}
                placeholder="Ghi rõ mục đích gán / thu hồi quyền"
                value={reason}
                onChange={(event) => setReason(event.target.value)}
                required
              />
            </label>
          </div>

          {preview ? (
            <div className="state-box" role="status" style={{ marginTop: 12 }}>
              <strong>Dry-run hợp lệ:</strong> {preview.action} · Target{" "}
              <code>{preview.targetUserId}</code> ({preview.targetStatus})
              {preview.roleCode ? ` · Role ${preview.roleCode}` : ""}
              {preview.scopeType ? ` · Scope ${preview.scopeType}=${preview.scopeId}` : ""}
              <div className="muted-note">payloadHash: <code>{preview.payloadHash}</code></div>
            </div>
          ) : null}

          <div className="form-actions">
            <button className="bank-button secondary" disabled={busy} onClick={() => void handleDryRun()} type="button">
              Kiểm tra trước (Dry-run)
            </button>
            <button className="bank-button" disabled={busy} type="submit">
              Gửi yêu cầu
            </button>
          </div>
        </form>
      </section>

      <section className="bank-panel" aria-labelledby="role-requests-title">
        <div className="panel-heading">
          <h2 id="role-requests-title">Danh sách yêu cầu gán / thu hồi quyền</h2>
          <button
            className="bank-button secondary"
            onClick={() => setRefreshKey((value) => value + 1)}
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
                setStatusFilter(event.target.value);
                setPage(0);
              }}
            >
              <option value="">Tất cả trạng thái</option>
              {ROLE_REQUEST_STATUSES.map((status) => (
                <option key={status} value={status}>
                  {roleRequestStatusLabel(status)} ({status})
                </option>
              ))}
            </select>
          </label>
        </div>

        {listError ? (
          <div className="state-box" role="alert">{listError}</div>
        ) : !requestPage ? (
          <div className="state-box" role="status">Đang tải danh sách yêu cầu…</div>
        ) : requestPage.items.length === 0 ? (
          <div className="state-box">Chưa có yêu cầu gán / thu hồi role nào.</div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Mã yêu cầu</th>
                  <th>Hành động</th>
                  <th>Target User</th>
                  <th>Ticket / Lý do</th>
                  <th>Trạng thái</th>
                  <th>Thời gian</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {requestPage.items.map((item) => (
                  <tr key={item.requestId}>
                    <td><code>{item.requestId.slice(0, 8)}…</code></td>
                    <td><strong>{item.action}</strong></td>
                    <td><code>{item.targetUserId.slice(0, 8)}…</code></td>
                    <td>
                      <code>{item.ticketReference}</code>
                      <div className="muted-note">{item.reason}</div>
                    </td>
                    <td>
                      <StatusBadge tone={roleRequestStatusTone(item.status)}>
                        {roleRequestStatusLabel(item.status)}
                      </StatusBadge>
                    </td>
                    <td>{formatDate(item.submittedAt)}</td>
                    <td>
                      {item.status === "PENDING_APPROVAL" ? (
                        <button
                          className="bank-button secondary"
                          disabled={busy}
                          onClick={() => void handleWorkflow(item.requestId, item.payloadHash, "approve")}
                          type="button"
                        >
                          Duyệt
                        </button>
                      ) : item.status === "APPROVED" ? (
                        <button
                          className="bank-button"
                          disabled={busy}
                          onClick={() => void handleWorkflow(item.requestId, item.payloadHash, "apply")}
                          type="button"
                        >
                          Áp dụng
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
        )}

        {requestPage ? (
          <div className="pagination-row">
            <span className="muted-note">
              Trang {requestPage.page + 1} / {totalPages} · Tổng {requestPage.total} yêu cầu
            </span>
            <div className="inline-actions">
              <button
                className="bank-button secondary"
                disabled={requestPage.page <= 0}
                onClick={() => setPage((value) => Math.max(0, value - 1))}
                type="button"
              >
                Trang trước
              </button>
              <button
                className="bank-button secondary"
                disabled={(requestPage.page + 1) * requestPage.size >= requestPage.total}
                onClick={() => setPage((value) => value + 1)}
                type="button"
              >
                Trang sau
              </button>
            </div>
          </div>
        ) : null}
      </section>
    </div>
  );
}
