"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { DateOfBirthPicker } from "@corebank/ui/date-of-birth-picker";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  parsePartyLookupResponse,
  partyLookupErrorMessage,
  requestPartyLookupBff,
} from "@corebank/api-contracts/party-lookup";
import type {
  PartyLookupResponse,
  PartySummary,
} from "@corebank/api-contracts/party-lookup";

type LookupState =
  | { status: "loading" }
  | { status: "ready"; data: PartyLookupResponse }
  | { status: "error"; error: string; statusCode: number; detail?: string };

type Filters = {
  q: string;
  partyType: "" | "INDIVIDUAL" | "ORGANIZATION";
  status: "" | "ACTIVE" | "INACTIVE";
  limit: "10" | "20" | "50";
};

const DEFAULT_FILTERS: Filters = {
  q: "",
  partyType: "",
  status: "",
  limit: "20",
};

function partyTypeLabel(partyType: PartySummary["partyType"]): string {
  return partyType === "INDIVIDUAL" ? "Cá nhân" : "Tổ chức";
}

function partyStatusLabel(status: PartySummary["status"]): string {
  return status === "ACTIVE" ? "Hoạt động" : "Ngưng hoạt động";
}

function formatDate(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

export function CustomerDirectoryWorkspace() {
  const [draft, setDraft] = useState<Filters>(DEFAULT_FILTERS);
  const [applied, setApplied] = useState<Filters>(DEFAULT_FILTERS);
  const [refreshKey, setRefreshKey] = useState(0);
  const [state, setState] = useState<LookupState>({ status: "loading" });
  const [selectedPartyId, setSelectedPartyId] = useState<string | null>(null);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [editOpen, setEditOpen] = useState(false);
  const [editDisplayName, setEditDisplayName] = useState("");
  const [editBranchId, setEditBranchId] = useState("");
  const [editVersion, setEditVersion] = useState<number | null>(null);
  const [editBusy, setEditBusy] = useState(false);
  const [editMessage, setEditMessage] = useState<string | null>(null);
  const [editError, setEditError] = useState<string | null>(null);

  const [createOpen, setCreateOpen] = useState(false);
  const [createType, setCreateType] = useState<"INDIVIDUAL" | "ORGANIZATION">("ORGANIZATION");
  const [createDisplayName, setCreateDisplayName] = useState("");
  const [createFirstName, setCreateFirstName] = useState("");
  const [createLastName, setCreateLastName] = useState("");
  const [createDob, setCreateDob] = useState("");
  const [createHash, setCreateHash] = useState("");
  const [createBusy, setCreateBusy] = useState(false);
  const [createError, setCreateError] = useState<string | null>(null);
  const [createNotice, setCreateNotice] = useState<string | null>(null);
  const [dupChecking, setDupChecking] = useState(false);
  const [dupCandidates, setDupCandidates] = useState<{ partyId: string; displayName: string; status: string }[] | null>(null);

  useEffect(() => {
    let active = true;
    const params = new URLSearchParams({ limit: applied.limit });
    if (applied.q.trim()) params.set("q", applied.q.trim());
    if (applied.partyType) params.set("partyType", applied.partyType);
    if (applied.status) params.set("status", applied.status);

    void requestPartyLookupBff(`/api/customers/lookup?${params.toString()}`)
      .then((result) => {
        if (!active) return;
        if (!result.ok) {
          setState({
            status: "error",
            error: result.error,
            statusCode: result.status,
            ...(result.problem?.detail ? { detail: result.problem.detail } : {}),
          });
          return;
        }
        const parsed = parsePartyLookupResponse(result.payload);
        if (!parsed) {
          setState({
            status: "error",
            error: "invalid_response",
            statusCode: 502,
          });
          return;
        }
        setState({ status: "ready", data: parsed });
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof TypeError) {
          setState({
            status: "error",
            error: "unavailable",
            statusCode: 503,
          });
          return;
        }
        throw cause;
      });

    return () => {
      active = false;
    };
  }, [applied, refreshKey]);

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSelectedPartyId(null);
    setState({ status: "loading" });
    setApplied({ ...draft, q: draft.q.trim() });
    setRefreshKey((value) => value + 1);
  }

  function handleReset() {
    setDraft(DEFAULT_FILTERS);
    setSelectedPartyId(null);
    setState({ status: "loading" });
    setApplied(DEFAULT_FILTERS);
    setRefreshKey((value) => value + 1);
  }

  async function copyPartyId(partyId: string) {
    try {
      await navigator.clipboard.writeText(partyId);
      setCopiedId(partyId);
      setTimeout(() => {
        setCopiedId((current) => (current === partyId ? null : current));
      }, 2000);
    } catch {
      // Clipboard may be unavailable in restricted browser contexts.
    }
  }

  async function openKycEdit(party: PartySummary) {
    setEditError(null);
    setEditMessage(null);
    setEditOpen(true);
    setEditDisplayName(party.displayName);
    setEditBranchId(party.managingBranchId);
    setEditVersion(null);
    setEditBusy(true);
    try {
      const response = await fetch(`/api/customers/${party.partyId}`, {
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setEditError(
          response.status === 403
            ? "Tài khoản chưa có quyền party:read trên hồ sơ này (403)."
            : "Không tải được phiên bản hiện tại của hồ sơ khách hàng.",
        );
        return;
      }
      const detail = (await response.json()) as {
        displayName?: string;
        managingBranchId?: string;
        version?: number;
      };
      if (typeof detail.displayName === "string") setEditDisplayName(detail.displayName);
      if (typeof detail.managingBranchId === "string") setEditBranchId(detail.managingBranchId);
      if (typeof detail.version === "number") setEditVersion(detail.version);
    } finally {
      setEditBusy(false);
    }
  }

  async function saveKycUpdate(event: FormEvent<HTMLFormElement>, partyId: string) {
    event.preventDefault();
    if (editVersion === null) {
      setEditError("Chưa tải được version hồ sơ; vui lòng đóng và mở lại biểu mẫu.");
      return;
    }
    setEditError(null);
    setEditMessage(null);
    setEditBusy(true);
    try {
      const response = await fetch(`/api/customers/${partyId}`, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify({
          displayName: editDisplayName.trim(),
          managingBranchId: editBranchId.trim(),
          version: editVersion,
        }),
      });
      if (!response.ok) {
        setEditError(
          response.status === 403
            ? "Cập nhật hồ sơ yêu cầu quyền party:update trên hồ sơ này (403)."
            : response.status === 409
              ? "Xung đột version (hồ sơ đã bị sửa bởi người khác). Vui lòng tải lại (409)."
              : "Không thể cập nhật hồ sơ khách hàng.",
        );
        return;
      }
      setEditMessage("Đã cập nhật hồ sơ khách hàng thành công.");
      setEditOpen(false);
      setRefreshKey((value) => value + 1);
    } finally {
      setEditBusy(false);
    }
  }

  async function handleCheckDuplicates() {
    if (!createDisplayName.trim()) {
      setCreateError("Nhập tên hiển thị trước khi kiểm tra trùng lặp.");
      return;
    }
    setCreateError(null);
    setDupChecking(true);
    try {
      const qs = new URLSearchParams({
        displayName: createDisplayName.trim(),
        partyType: createType,
        ...(createHash.trim() ? { nationalIdHash: createHash.trim() } : {}),
      });
      const response = await fetch(`/api/customers/duplicates?${qs.toString()}`, {
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setCreateError("Không thể kiểm tra trùng lặp lúc này.");
        return;
      }
      const data = (await response.json()) as {
        items?: { partyId: string; displayName: string; status: string }[];
      };
      setDupCandidates(Array.isArray(data.items) ? data.items : []);
    } finally {
      setDupChecking(false);
    }
  }

  async function handleCreateParty(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setCreateError(null);
    setCreateNotice(null);
    setCreateBusy(true);
    try {
      const body = createType === "ORGANIZATION"
        ? { partyType: "ORGANIZATION", displayName: createDisplayName.trim() }
        : {
            partyType: "INDIVIDUAL",
            displayName: createDisplayName.trim(),
            individualProfile: {
              firstName: createFirstName.trim(),
              lastName: createLastName.trim(),
              dateOfBirth: createDob,
              ...(createHash.trim() ? { nationalIdHash: createHash.trim() } : {}),
            },
          };
      const response = await fetch("/api/customers", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "Idempotency-Key": `party-${crypto.randomUUID()}`,
        },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify(body),
      });
      if (!response.ok) {
        setCreateError(
          response.status === 403
            ? "Tạo Party yêu cầu quyền party-service:party:create (403)."
            : response.status === 400
              ? "Dữ liệu chưa hợp lệ. Kiểm tra tên hiển thị và hồ sơ cá nhân (400)."
              : "Không thể tạo Party lúc này.",
        );
        return;
      }
      const created = (await response.json()) as { partyId?: string; displayName?: string };
      setCreateNotice(`Đã tạo Party ${created.displayName ?? ""} (ID: ${created.partyId ?? "—"}).`);
      setCreateDisplayName("");
      setCreateFirstName("");
      setCreateLastName("");
      setCreateDob("");
      setCreateHash("");
      setRefreshKey((value) => value + 1);
    } finally {
      setCreateBusy(false);
    }
  }

  const selectedCustomer = state.status === "ready" && selectedPartyId
    ? state.data.items.find((item) => item.partyId === selectedPartyId) ?? null
    : null;

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="customer-search-title">
        <div className="panel-heading">
          <h2 id="customer-search-title">Tìm kiếm khách hàng</h2>
          <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
            <StatusBadge tone="warning">BRANCH-SCOPED</StatusBadge>
            <button
              className="bank-button secondary"
              onClick={() => setCreateOpen((open) => !open)}
              type="button"
            >
              {createOpen ? "Đóng form tạo mới" : "Tạo Party mới"}
            </button>
          </div>
        </div>
        {createNotice ? (
          <div className="state-box" role="status" style={{ margin: "0 22px 14px" }}>
            <strong>{createNotice}</strong>
          </div>
        ) : null}
        {createOpen ? (
          <form
            className="bank-form"
            onSubmit={(event) => void handleCreateParty(event)}
            style={{ borderBottom: "1px solid var(--border, #d8dee6)", marginBottom: 12, paddingBottom: 16 }}
            noValidate
          >
            <div className="form-grid">
              <label>
                Loại Party
                <select
                  value={createType}
                  onChange={(event) =>
                    setCreateType(event.target.value as "INDIVIDUAL" | "ORGANIZATION")
                  }
                >
                  <option value="ORGANIZATION">Tổ chức (ORGANIZATION)</option>
                  <option value="INDIVIDUAL">Cá nhân (INDIVIDUAL)</option>
                </select>
              </label>
              <label>
                Tên hiển thị <span aria-hidden="true">*</span>
                <input
                  maxLength={200}
                  required
                  value={createDisplayName}
                  onChange={(event) => setCreateDisplayName(event.target.value)}
                />
              </label>
              {createType === "INDIVIDUAL" ? (
                <>
                  <label>
                    Họ <span aria-hidden="true">*</span>
                    <input maxLength={120} required value={createLastName} onChange={(e) => setCreateLastName(e.target.value)} />
                  </label>
                  <label>
                    Tên <span aria-hidden="true">*</span>
                    <input maxLength={120} required value={createFirstName} onChange={(e) => setCreateFirstName(e.target.value)} />
                  </label>
                  <div className="dob-form-field">
                    <label htmlFor="customer-directory-date-of-birth">
                      Ngày sinh <span aria-hidden="true">*</span>
                    </label>
                    <DateOfBirthPicker
                      id="customer-directory-date-of-birth"
                      onChange={setCreateDob}
                      value={createDob}
                    />
                  </div>
                  <label>
                    National ID Hash (tùy chọn)
                    <input maxLength={256} value={createHash} onChange={(e) => setCreateHash(e.target.value)} />
                  </label>
                </>
              ) : null}
            </div>
            {createError ? <p className="field-error" role="alert">{createError}</p> : null}
            {dupCandidates !== null ? (
              dupCandidates.length === 0 ? (
                <p className="muted-note" role="status">Không phát hiện hồ sơ nghi ngờ trùng lặp trong chi nhánh.</p>
              ) : (
                <div className="state-box" role="alert" style={{ marginBottom: 12 }}>
                  <strong>Cảnh báo: Phát hiện {dupCandidates.length} hồ sơ nghi ngờ trùng lặp (cần rà soát thủ công)</strong>
                  <ul style={{ margin: "6px 0 0", paddingLeft: 18 }}>
                    {dupCandidates.map((c) => (
                      <li key={c.partyId}>
                        <strong>{c.displayName}</strong> · {c.status} · <code>{c.partyId}</code>
                      </li>
                    ))}
                  </ul>
                </div>
              )
            ) : null}
            <div className="form-actions" style={{ gap: 8 }}>
              <button
                className="bank-button secondary"
                disabled={dupChecking || createBusy}
                onClick={() => void handleCheckDuplicates()}
                type="button"
              >
                {dupChecking ? "Đang kiểm tra…" : "Kiểm tra trùng lặp"}
              </button>
              <button className="bank-button" disabled={createBusy} type="submit">
                {createBusy ? "Đang tạo…" : "Tạo Party"}
              </button>
            </div>
          </form>
        ) : null}
        <p className="panel-note">
          Chỉ hiển thị thông tin nhận diện tối thiểu (không trả số giấy tờ hoặc dữ liệu nhạy cảm) của các khách hàng
          thuộc phạm vi chi nhánh hiện tại.
        </p>

        <form className="bank-form" onSubmit={handleSearch} noValidate>
          <div className="form-grid">
            <label className="full-row">
              Từ khóa (tên hiển thị hoặc đầu mã Party UUID)
              <input
                autoComplete="off"
                maxLength={100}
                placeholder="Ví dụ: Nguyen Van A hoặc c1000000…"
                type="search"
                value={draft.q}
                onChange={(event) => setDraft((current) => ({ ...current, q: event.target.value }))}
              />
            </label>
            <label>
              Loại khách hàng
              <select
                value={draft.partyType}
                onChange={(event) =>
                  setDraft((current) => ({
                    ...current,
                    partyType: event.target.value as Filters["partyType"],
                  }))
                }
              >
                <option value="">Tất cả loại</option>
                <option value="INDIVIDUAL">Cá nhân (INDIVIDUAL)</option>
                <option value="ORGANIZATION">Tổ chức (ORGANIZATION)</option>
              </select>
            </label>
            <label>
              Trạng thái
              <select
                value={draft.status}
                onChange={(event) =>
                  setDraft((current) => ({
                    ...current,
                    status: event.target.value as Filters["status"],
                  }))
                }
              >
                <option value="">Tất cả trạng thái</option>
                <option value="ACTIVE">Hoạt động (ACTIVE)</option>
                <option value="INACTIVE">Ngưng hoạt động (INACTIVE)</option>
              </select>
            </label>
            <label>
              Số kết quả tối đa
              <select
                value={draft.limit}
                onChange={(event) =>
                  setDraft((current) => ({
                    ...current,
                    limit: event.target.value as Filters["limit"],
                  }))
                }
              >
                <option value="10">10</option>
                <option value="20">20</option>
                <option value="50">50</option>
              </select>
            </label>
          </div>
          <div className="form-actions">
            <button className="bank-button" disabled={state.status === "loading"} type="submit">
              {state.status === "loading" ? "Đang tìm kiếm…" : "Tìm khách hàng"}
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

      <section className="bank-panel" aria-labelledby="customer-results-title">
        <div className="panel-heading">
          <h2 id="customer-results-title">Kết quả tra cứu</h2>
          {state.status === "ready" ? (
            <span className="muted-note">
              Chi nhánh: <code>{state.data.branchId}</code> · Tổng: <strong>{state.data.total}</strong>
            </span>
          ) : null}
        </div>

        {state.status === "loading" ? (
          <div className="state-box" role="status">Đang tải danh sách khách hàng trong chi nhánh…</div>
        ) : null}

        {state.status === "error" ? (
          <div className="state-box" role="alert">
            <strong>Không thể tra cứu khách hàng ({state.statusCode})</strong>
            <p>{partyLookupErrorMessage(state.error)}</p>
            {state.detail ? <p className="muted-note">{state.detail}</p> : null}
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
          state.data.items.length === 0 ? (
            <div className="state-box">
              Không tìm thấy khách hàng nào phù hợp với bộ lọc trong phạm vi chi nhánh.
            </div>
          ) : (
            <div className="data-table-scroll">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Tên hiển thị</th>
                    <th>Mã Party</th>
                    <th>Loại</th>
                    <th>Trạng thái</th>
                    <th>Ngày tạo</th>
                    <th>Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {state.data.items.map((item) => (
                    <tr key={item.partyId}>
                      <td><strong>{item.displayName}</strong></td>
                      <td>
                        <code>{item.partyId.slice(0, 8)}…</code>{" "}
                        <button
                          className="link-button"
                          onClick={() => void copyPartyId(item.partyId)}
                          type="button"
                        >
                          {copiedId === item.partyId ? "Đã chép" : "Chép"}
                        </button>
                      </td>
                      <td>{partyTypeLabel(item.partyType)}</td>
                      <td>
                        <StatusBadge tone={item.status === "ACTIVE" ? "success" : "neutral"}>
                          {partyStatusLabel(item.status)}
                        </StatusBadge>
                      </td>
                      <td>{formatDate(item.createdAt)}</td>
                      <td>
                        <button
                          className="link-button"
                          onClick={() =>
                            setSelectedPartyId((current) =>
                              current === item.partyId ? null : item.partyId,
                            )
                          }
                          type="button"
                        >
                          {selectedPartyId === item.partyId ? "Ẩn" : "Chi tiết"}
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )
        ) : null}
      </section>

      {selectedCustomer ? (
        <section className="bank-panel" aria-labelledby="customer-detail-title">
          <div className="panel-heading">
            <h2 id="customer-detail-title">Tóm tắt hồ sơ khách hàng</h2>
            <StatusBadge tone={selectedCustomer.status === "ACTIVE" ? "success" : "neutral"}>
              {selectedCustomer.status}
            </StatusBadge>
          </div>
          <div className="form-grid" style={{ padding: "0 22px 18px" }}>
            <div>
              <p className="muted-note">Tên hiển thị</p>
              <strong>{selectedCustomer.displayName}</strong>
            </div>
            <div>
              <p className="muted-note">Loại khách hàng</p>
              <strong>{partyTypeLabel(selectedCustomer.partyType)} ({selectedCustomer.partyType})</strong>
            </div>
            <div>
              <p className="muted-note">Mã Party (UUID)</p>
              <p>
                <code>{selectedCustomer.partyId}</code>{" "}
                <button
                  className="link-button"
                  onClick={() => void copyPartyId(selectedCustomer.partyId)}
                  type="button"
                >
                  {copiedId === selectedCustomer.partyId ? "Đã chép" : "Sao chép"}
                </button>
              </p>
            </div>
            <div>
              <p className="muted-note">Chi nhánh quản lý</p>
              <code>{selectedCustomer.managingBranchId}</code>
            </div>
            <div>
              <p className="muted-note">Ngày tạo hồ sơ</p>
              <span>{formatDate(selectedCustomer.createdAt)}</span>
            </div>
          </div>
          <div className="form-actions" style={{ padding: "0 22px 20px", flexWrap: "wrap" }}>
            <button
              className="bank-button secondary"
              onClick={() => void openKycEdit(selectedCustomer)}
              type="button"
            >
              Cập nhật hồ sơ (KYC)
            </button>
            <Link className="bank-button" href="/accounts/open">
              Mở tài khoản
            </Link>
            <Link className="bank-button secondary" href="/user-provisioning">
              Liên kết user
            </Link>
            <Link className="bank-button secondary" href="/accounts/lifecycle">
              Vòng đời tài khoản
            </Link>
          </div>
          {editMessage ? (
            <div className="state-box" role="status" style={{ margin: "0 22px 18px" }}>
              <strong>{editMessage}</strong>
            </div>
          ) : null}
          {editOpen ? (
            <form
              className="bank-form"
              onSubmit={(event) => void saveKycUpdate(event, selectedCustomer.partyId)}
              style={{ borderTop: "1px solid var(--border, #d8dee6)", paddingTop: 16 }}
              noValidate
            >
              <div className="form-grid">
                <label>
                  Tên hiển thị <span aria-hidden="true">*</span>
                  <input
                    maxLength={200}
                    required
                    value={editDisplayName}
                    onChange={(event) => setEditDisplayName(event.target.value)}
                  />
                </label>
                <label>
                  Chi nhánh quản lý (UUID) <span aria-hidden="true">*</span>
                  <input
                    maxLength={36}
                    required
                    value={editBranchId}
                    onChange={(event) => setEditBranchId(event.target.value)}
                  />
                </label>
              </div>
              {editError ? <p className="field-error" role="alert">{editError}</p> : null}
              <div className="form-actions">
                <button className="bank-button" disabled={editBusy || editVersion === null} type="submit">
                  {editBusy ? "Đang lưu…" : `Lưu cập nhật (v${editVersion ?? "?"})`}
                </button>
                <button
                  className="bank-button secondary"
                  onClick={() => setEditOpen(false)}
                  type="button"
                >
                  Đóng
                </button>
              </div>
            </form>
          ) : null}
        </section>
      ) : null}
    </div>
  );
}
