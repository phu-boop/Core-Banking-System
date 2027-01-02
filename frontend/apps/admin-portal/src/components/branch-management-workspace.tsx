"use client";

import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  branchErrorMessage,
  branchStatusTone,
  buildBranchListQuery,
  parseBranch,
  parseBranchPage,
  requestBranchBff,
  validateCreateBranchInput,
  type Branch,
  type BranchPage,
  type BranchStatus,
} from "@corebank/api-contracts/branch";
import { StatusBadge } from "@corebank/ui/status-badge";

function formatTimestamp(value: string) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString("vi-VN");
}

export function BranchManagementWorkspace() {
  const [statusFilter, setStatusFilter] = useState<"" | BranchStatus>("");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<BranchPage | null>(null);
  const [selected, setSelected] = useState<Branch | null>(null);
  const [loading, setLoading] = useState(true);
  const [listError, setListError] = useState<string | null>(null);

  const [code, setCode] = useState("");
  const [name, setName] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);
  const [createSuccess, setCreateSuccess] = useState<string | null>(null);

  const [editName, setEditName] = useState("");
  const [editStatus, setEditStatus] = useState<BranchStatus>("ACTIVE");
  const [editBusy, setEditBusy] = useState(false);
  const [editError, setEditError] = useState<string | null>(null);
  const [editSuccess, setEditSuccess] = useState<string | null>(null);

  const loadBranches = useCallback(async (targetPage: number, targetStatus: "" | BranchStatus) => {
    setLoading(true);
    setListError(null);
    const query = buildBranchListQuery({
      ...(targetStatus ? { status: targetStatus } : {}),
      page: targetPage,
      size: 20,
    });
    const result = await requestBranchBff(`/api/branches?${query}`);
    setLoading(false);
    if (!result.ok) {
      setData(null);
      setListError(branchErrorMessage(result.problem?.code, result.error));
      return;
    }
    const parsed = parseBranchPage(result.payload);
    if (!parsed) {
      setData(null);
      setListError(branchErrorMessage(undefined, "invalid_response"));
      return;
    }
    setData(parsed);
  }, []);

  useEffect(() => {
    let cancelled = false;
    const query = buildBranchListQuery({
      ...(statusFilter ? { status: statusFilter } : {}),
      page,
      size: 20,
    });
    requestBranchBff(`/api/branches?${query}`).then((result) => {
      if (cancelled) return;
      setLoading(false);
      if (!result.ok) {
        setData(null);
        setListError(branchErrorMessage(result.problem?.code, result.error));
        return;
      }
      const parsed = parseBranchPage(result.payload);
      if (!parsed) {
        setData(null);
        setListError(branchErrorMessage(undefined, "invalid_response"));
        return;
      }
      setListError(null);
      setData(parsed);
    });
    return () => {
      cancelled = true;
    };
  }, [page, statusFilter]);

  async function handleInspect(branchId: string) {
    setListError(null);
    const result = await requestBranchBff(`/api/branches/${branchId}`);
    if (!result.ok) {
      setListError(branchErrorMessage(result.problem?.code, result.error));
      return;
    }
    const parsed = parseBranch(result.payload);
    if (!parsed) {
      setListError(branchErrorMessage(undefined, "invalid_response"));
      return;
    }
    setSelected(parsed);
    setEditName(parsed.name);
    setEditStatus(parsed.status);
    setEditError(null);
    setEditSuccess(null);
  }

  async function handleUpdateBranch(event: FormEvent) {
    event.preventDefault();
    if (!selected) return;
    setEditError(null);
    setEditSuccess(null);
    if (!editName.trim() || editName.trim().length > 120) {
      setEditError("Tên chi nhánh bắt buộc và tối đa 120 ký tự.");
      return;
    }
    setEditBusy(true);
    const result = await requestBranchBff(`/api/branches/${selected.branchId}`, {
      method: "PATCH",
      body: { name: editName.trim(), status: editStatus },
    });
    setEditBusy(false);
    if (!result.ok) {
      setEditError(branchErrorMessage(result.problem?.code, result.error));
      return;
    }
    const updated = parseBranch(result.payload);
    if (!updated) {
      setEditError(branchErrorMessage(undefined, "invalid_response"));
      return;
    }
    setSelected(updated);
    setEditSuccess(`Đã cập nhật chi nhánh ${updated.code} (${updated.status}).`);
    await loadBranches(page, statusFilter);
  }

  async function handleCreate(event: FormEvent) {
    event.preventDefault();
    setCreateError(null);
    setCreateSuccess(null);
    const validated = validateCreateBranchInput({ code, name });
    if (!validated) {
      setCreateError(branchErrorMessage("BRANCH.INVALID_BRANCH", "validation_failed"));
      return;
    }
    setSubmitting(true);
    const result = await requestBranchBff("/api/branches", {
      method: "POST",
      body: validated,
    });
    setSubmitting(false);
    if (!result.ok) {
      setCreateError(branchErrorMessage(result.problem?.code, result.error));
      return;
    }
    const created = parseBranch(result.payload);
    if (!created) {
      setCreateError(branchErrorMessage(undefined, "invalid_response"));
      return;
    }
    setCode("");
    setName("");
    setCreateSuccess(`Đã tạo chi nhánh ${created.code} — ${created.name}.`);
    setSelected(created);
    await loadBranches(0, statusFilter);
    setPage(0);
  }

  const totalPages = data ? Math.max(1, Math.ceil(data.totalElements / data.size)) : 1;

  return (
    <div style={{ display: "grid", gap: "1.25rem" }}>
      <section className="panel" aria-labelledby="branch-create-heading">
        <div className="panel-header">
          <div>
            <h2 id="branch-create-heading">Tạo chi nhánh mới</h2>
            <p className="muted">
              Yêu cầu role <code>branch-service:branch-catalog-admin</code> trên Keycloak; thao tác được ghi audit tự động.
            </p>
          </div>
        </div>
        <form onSubmit={handleCreate} className="bank-form">
          <div style={{ display: "grid", gap: "0.9rem", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))" }}>
            <label className="form-field">
              <span>Mã chi nhánh</span>
              <input
                className="bank-input"
                value={code}
                onChange={(e) => setCode(e.target.value)}
                maxLength={32}
                placeholder="vd: HCM-002"
                required
              />
            </label>
            <label className="form-field">
              <span>Tên chi nhánh</span>
              <input
                className="bank-input"
                value={name}
                onChange={(e) => setName(e.target.value)}
                maxLength={120}
                placeholder="vd: Chi nhánh Quận 1"
                required
              />
            </label>
          </div>
          <div style={{ display: "flex", gap: "0.75rem", marginTop: "1rem", alignItems: "center", flexWrap: "wrap" }}>
            <button className="bank-button" type="submit" disabled={submitting}>
              {submitting ? "Đang tạo..." : "Tạo chi nhánh"}
            </button>
          </div>
          {createError ? <p className="field-error" role="alert" style={{ marginTop: "0.75rem" }}>{createError}</p> : null}
          {createSuccess ? <p style={{ marginTop: "0.75rem", fontWeight: 600 }} role="status">{createSuccess}</p> : null}
        </form>
      </section>

      <section className="panel" aria-labelledby="branch-list-heading">
        <div className="panel-header" style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: "1rem", flexWrap: "wrap" }}>
          <div>
            <h2 id="branch-list-heading">Danh sách chi nhánh trong phạm vi</h2>
            <p className="muted">
              Chỉ hiển thị các chi nhánh mà bạn được cấp quyền <code>branch:read</code> từ Identity Service.
            </p>
          </div>
          <div style={{ display: "flex", gap: "0.6rem", alignItems: "center" }}>
            <select
              className="bank-input"
              aria-label="Lọc theo trạng thái"
              value={statusFilter}
              onChange={(e) => {
                setStatusFilter(e.target.value as "" | BranchStatus);
                setPage(0);
              }}
            >
              <option value="">Tất cả trạng thái</option>
              <option value="ACTIVE">ACTIVE</option>
              <option value="INACTIVE">INACTIVE</option>
            </select>
            <button
              type="button"
              className="bank-button secondary"
              onClick={() => void loadBranches(page, statusFilter)}
              disabled={loading}
            >
              Tải lại
            </button>
          </div>
        </div>

        {listError ? <p className="field-error" role="alert">{listError}</p> : null}

        {loading ? (
          <p className="muted">Đang tải danh sách chi nhánh...</p>
        ) : !data || data.items.length === 0 ? (
          <p className="muted">Chưa có chi nhánh nào trong phạm vi hiển thị.</p>
        ) : (
          <>
            <div className="table-wrap" style={{ overflowX: "auto" }}>
              <table className="bank-table" style={{ width: "100%", borderCollapse: "collapse" }}>
                <thead>
                  <tr>
                    <th>Mã</th>
                    <th>Tên chi nhánh</th>
                    <th>Trạng thái</th>
                    <th>Cập nhật</th>
                    <th>Chi tiết</th>
                  </tr>
                </thead>
                <tbody>
                  {data.items.map((branch) => (
                    <tr key={branch.branchId}>
                      <td><code>{branch.code}</code></td>
                      <td>{branch.name}</td>
                      <td>
                        <StatusBadge tone={branchStatusTone(branch.status)}>
                          {branch.status}
                        </StatusBadge>
                      </td>
                      <td style={{ whiteSpace: "nowrap" }}>{formatTimestamp(branch.updatedAt)}</td>
                      <td>
                        <button
                          type="button"
                          className="bank-button secondary"
                          onClick={() => void handleInspect(branch.branchId)}
                        >
                          Xem
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginTop: "1rem" }}>
              <span className="muted">Trang {data.page + 1} / {totalPages} (tổng {data.totalElements})</span>
              <div style={{ display: "flex", gap: "0.5rem" }}>
                <button
                  type="button"
                  className="bank-button secondary"
                  disabled={page <= 0 || loading}
                  onClick={() => setPage((current) => Math.max(0, current - 1))}
                >
                  Trước
                </button>
                <button
                  type="button"
                  className="bank-button secondary"
                  disabled={page + 1 >= totalPages || loading}
                  onClick={() => setPage((current) => current + 1)}
                >
                  Sau
                </button>
              </div>
            </div>
          </>
        )}
      </section>

      {selected ? (
        <section className="panel" aria-labelledby="branch-detail-heading">
          <div className="panel-header" style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
            <h2 id="branch-detail-heading">Chi tiết chi nhánh</h2>
            <button type="button" className="bank-button secondary" onClick={() => setSelected(null)}>
              Đóng
            </button>
          </div>
          <dl style={{ display: "grid", gap: "0.65rem", gridTemplateColumns: "minmax(140px, 190px) 1fr", margin: 0 }}>
            <dt className="muted">Branch ID</dt><dd><code>{selected.branchId}</code></dd>
            <dt className="muted">Mã chi nhánh</dt><dd><code>{selected.code}</code></dd>
            <dt className="muted">Tên chi nhánh</dt><dd>{selected.name}</dd>
            <dt className="muted">Trạng thái</dt><dd><StatusBadge tone={branchStatusTone(selected.status)}>{selected.status}</StatusBadge></dd>
            <dt className="muted">Tạo lúc</dt><dd>{formatTimestamp(selected.createdAt)}</dd>
            <dt className="muted">Cập nhật lúc</dt><dd>{formatTimestamp(selected.updatedAt)}</dd>
          </dl>
          <form onSubmit={handleUpdateBranch} className="bank-form" style={{ marginTop: "1rem", borderTop: "1px solid var(--border, #d8dee6)", paddingTop: "1rem" }}>
            <div style={{ display: "grid", gap: "0.9rem", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))" }}>
              <label className="form-field">
                <span>Tên chi nhánh mới</span>
                <input
                  className="bank-input"
                  maxLength={120}
                  value={editName}
                  onChange={(e) => setEditName(e.target.value)}
                  required
                />
              </label>
              <label className="form-field">
                <span>Trạng thái</span>
                <select
                  className="bank-input"
                  value={editStatus}
                  onChange={(e) => setEditStatus(e.target.value as BranchStatus)}
                >
                  <option value="ACTIVE">ACTIVE</option>
                  <option value="INACTIVE">INACTIVE</option>
                </select>
              </label>
            </div>
            <div style={{ marginTop: "0.75rem" }}>
              <button className="bank-button" type="submit" disabled={editBusy}>
                {editBusy ? "Đang lưu..." : "Lưu thay đổi"}
              </button>
            </div>
            {editError ? <p className="field-error" role="alert" style={{ marginTop: "0.5rem" }}>{editError}</p> : null}
            {editSuccess ? <p role="status" style={{ marginTop: "0.5rem", fontWeight: 600 }}>{editSuccess}</p> : null}
          </form>
        </section>
      ) : null}
    </div>
  );
}
