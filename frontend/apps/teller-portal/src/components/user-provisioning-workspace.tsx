"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  describeProvisioningError,
  isUuid,
  parseProvisioningListResponse,
  parseProvisioningResponse,
  parseRoleVersionOptions,
  provisioningRequestTypeLabel,
  provisioningStatusLabel,
  provisioningStatusTone,
  requestProvisioningBff,
  validateCreateRequestInput,
} from "@corebank/api-contracts/user-provisioning";
import type {
  AssignableRoleVersion,
  ProvisioningList,
  ProvisioningRequest,
} from "@corebank/api-contracts/user-provisioning";
import { ProvisioningErrorNotice, type ProvisioningErrorState } from "./provisioning-error-notice";
import { CustomerLookupInput } from "./customer-lookup-input";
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

type FormState = {
  requestType: "NEW_CUSTOMER" | "LINK_EXISTING_PARTY";
  username: string;
  email: string;
  kycReference: string;
  customerRequestReference: string;
  partyId: string;
  displayName: string;
  firstName: string;
  lastName: string;
  dateOfBirth: string;
  nationalIdHash: string;
  initialRoleVersionId: string;
  note: string;
};

const EMPTY_FORM: FormState = {
  requestType: "NEW_CUSTOMER",
  username: "",
  email: "",
  kycReference: "",
  customerRequestReference: "",
  partyId: "",
  displayName: "",
  firstName: "",
  lastName: "",
  dateOfBirth: "",
  nationalIdHash: "",
  initialRoleVersionId: "",
  note: "",
};

type ListState =
  | { status: "loading" }
  | { status: "ready"; branchId: string | null; list: ProvisioningList }
  | { status: "error"; error: ProvisioningErrorState };

type RoleVersionState =
  | { status: "loading" }
  | { status: "ready"; items: AssignableRoleVersion[] }
  | { status: "error"; error: ProvisioningErrorState };

function extractRequest(payload: unknown): ProvisioningRequest | null {
  if (typeof payload !== "object" || payload === null || Array.isArray(payload)) return null;
  return parseProvisioningResponse((payload as { request?: unknown }).request);
}

function buildCreatePayload(form: FormState): Record<string, unknown> {
  const payload: Record<string, unknown> = {
    requestType: form.requestType,
    username: form.username,
    email: form.email,
    kycReference: form.kycReference,
    customerRequestReference: form.customerRequestReference,
  };
  if (form.note.trim()) payload.note = form.note;
  if (form.initialRoleVersionId.trim()) {
    payload.initialRoleVersionId = form.initialRoleVersionId;
  }
  if (form.requestType === "LINK_EXISTING_PARTY") {
    payload.partyId = form.partyId;
    return payload;
  }
  payload.party = {
    partyType: "INDIVIDUAL",
    displayName: form.displayName,
    individualProfile: {
      firstName: form.firstName,
      lastName: form.lastName,
      dateOfBirth: form.dateOfBirth,
      ...(form.nationalIdHash.trim() ? { nationalIdHash: form.nationalIdHash } : {}),
    },
  };
  return payload;
}

function formatDate(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

function toErrorState(result: {
  status: number;
  error: string;
  code?: string;
}): ProvisioningErrorState {
  return {
    status: result.status,
    error: result.error,
    ...(result.code ? { code: result.code } : {}),
  };
}

export function UserProvisioningWorkspace() {
  const [form, setForm] = useState<FormState>(EMPTY_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [submitError, setSubmitError] = useState<ProvisioningErrorState | null>(null);
  const [created, setCreated] = useState<ProvisioningRequest | null>(null);
  const [busy, setBusy] = useState(false);
  const attempt = useRef<{ fingerprint: string; key: string } | null>(null);

  const [statusFilter, setStatusFilter] = useState("");
  const [page, setPage] = useState(0);
  const [refreshKey, setRefreshKey] = useState(0);
  const [listState, setListState] = useState<ListState>({ status: "loading" });
  const [roleRefreshKey, setRoleRefreshKey] = useState(0);
  const [roleVersionState, setRoleVersionState] = useState<RoleVersionState>({
    status: "loading",
  });

  useEffect(() => {
    let active = true;
    void requestProvisioningBff("/api/user-provisioning/role-versions")
      .then((result) => {
        if (!active) return;
        if (!result.ok) {
          setRoleVersionState({ status: "error", error: toErrorState(result) });
          return;
        }
        const parsed = parseRoleVersionOptions(result.payload);
        if (!parsed) {
          setRoleVersionState({
            status: "error",
            error: { status: 502, error: "invalid_response" },
          });
          return;
        }
        setRoleVersionState({ status: "ready", items: parsed.items });
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof TypeError) {
          setRoleVersionState({
            status: "error",
            error: { status: 503, error: "unavailable" },
          });
          return;
        }
        throw cause;
      });
    return () => {
      active = false;
    };
  }, [roleRefreshKey]);

  useEffect(() => {
    let active = true;
    const query = new URLSearchParams({ page: String(page), size: "20" });
    if (statusFilter) query.set("status", statusFilter);
    void requestProvisioningBff(`/api/user-provisioning/requests?${query.toString()}`)
      .then((result) => {
        if (!active) return;
        if (!result.ok) {
          setListState({ status: "error", error: toErrorState(result) });
          toastForError(result.error, undefined, {});
          return;
        }
        const list = parseProvisioningListResponse(result.payload);
        if (!list) {
          toastForError("invalid_response", undefined, {});
          setListState({
            status: "error",
            error: { status: 502, error: "invalid_response" },
          });
          return;
        }
        const rawBranch = (result.payload as { branchId?: unknown } | null)?.branchId;
        setListState({
          status: "ready",
          branchId: isUuid(rawBranch) ? rawBranch : null,
          list,
        });
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof TypeError) {
          toastForError("unavailable", undefined, {});
          setListState({
            status: "error",
            error: { status: 503, error: "unavailable" },
          });
          return;
        }
        throw cause;
      });
    return () => {
      active = false;
    };
  }, [page, statusFilter, refreshKey]);

  function updateField<K extends keyof FormState>(key: K, value: FormState[K]) {
    setForm((current) => ({ ...current, [key]: value }));
  }

  async function submitCreate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    setFormError(null);
    setSubmitError(null);
    setCreated(null);

    const payload = buildCreatePayload(form);
    const validated = validateCreateRequestInput(payload);
    if (!validated) {
      setFormError(
        "Thông tin chưa hợp lệ. Kiểm tra các trường bắt buộc, UUID Party/role và ngày sinh (YYYY-MM-DD).",
      );
      return;
    }
    const fingerprint = JSON.stringify(validated);
    if (attempt.current?.fingerprint !== fingerprint) {
      attempt.current = { fingerprint, key: crypto.randomUUID() };
    }
    setBusy(true);
    try {
      const result = await requestProvisioningBff("/api/user-provisioning/requests", {
        method: "POST",
        body: validated,
        idempotencyKey: attempt.current.key,
      });
      if (!result.ok) {
        setSubmitError(toErrorState(result));
        toastForError(result.error, undefined, {
          "conflict": "Username/email hoặc khóa idempotency đã tồn tại",
          "business-rejected": "Yêu cầu tạo user bị từ chối",
          "unavailable": "Dịch vụ tạm thời không khả dụng, thử lại với cùng yêu cầu",
        });
        return;
      }
      const request = extractRequest(result.payload);
      if (!request) {
        setSubmitError({ status: 502, error: "invalid_response" });
        toastForError("invalid_response", undefined, {});
        return;
      }
      setCreated(request);
      setForm(EMPTY_FORM);
      attempt.current = null;
      setListState({ status: "loading" });
      setPage(0);
      setRefreshKey((value) => value + 1);
    } finally {
      setBusy(false);
    }
  }

  const selectedRoleVersion = roleVersionState.status === "ready"
    ? roleVersionState.items.find((item) => item.roleVersionId === form.initialRoleVersionId) ?? null
    : null;

  const totalPages = listState.status === "ready"
    ? Math.max(1, Math.ceil(listState.list.total / listState.list.size))
    : 1;

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="create-request-title">
        <div className="panel-heading">
          <h2 id="create-request-title">Tạo yêu cầu user</h2>
          <StatusBadge tone="warning">NEW REQUEST</StatusBadge>
        </div>
        <p className="panel-note">
          Yêu cầu mới chỉ ghi nhận thông tin và ở trạng thái chờ duyệt. Party/Keycloak user chưa được tạo cho tới khi
          Branch Manager duyệt và IAM operator apply. Không có trường chọn chi nhánh: BFF gắn branch scope từ cấu hình
          server-side và backend vẫn kiểm tra grant.
        </p>
        {submitError ? <ProvisioningErrorNotice error={submitError} /> : null}
        {created ? (
          <div className="state-box" role="status">
            <strong>Đã gửi yêu cầu tạo user</strong>
            <p>
              Mã yêu cầu:{" "}
              <Link className="link-button" href={`/user-provisioning/${created.requestId}`}>
                <code>{created.requestId}</code>
              </Link>
            </p>
            <p>
              Trạng thái: <StatusBadge tone={provisioningStatusTone(created.status)}>
                {provisioningStatusLabel(created.status)}
              </StatusBadge>
            </p>
            <p className="muted-note">
              {created.username} · {created.email}
            </p>
          </div>
        ) : null}
        <form className="bank-form" onSubmit={(event) => void submitCreate(event)} noValidate>
          <div className="form-grid">
            <label>
              Loại yêu cầu
              <select
                value={form.requestType}
                onChange={(event) =>
                  updateField("requestType", event.target.value as FormState["requestType"])
                }
              >
                <option value="NEW_CUSTOMER">Khách hàng mới (NEW_CUSTOMER)</option>
                <option value="LINK_EXISTING_PARTY">Liên kết Party có sẵn (LINK_EXISTING_PARTY)</option>
              </select>
            </label>
            <label>
              Username <span aria-hidden="true">*</span>
              <input
                autoComplete="off"
                maxLength={255}
                required
                value={form.username}
                onChange={(event) => updateField("username", event.target.value)}
              />
            </label>
            <label>
              Email <span aria-hidden="true">*</span>
              <input
                autoComplete="off"
                maxLength={320}
                required
                type="email"
                value={form.email}
                onChange={(event) => updateField("email", event.target.value)}
              />
            </label>
            <label>
              KYC reference <span aria-hidden="true">*</span>
              <input
                autoComplete="off"
                maxLength={128}
                required
                value={form.kycReference}
                onChange={(event) => updateField("kycReference", event.target.value)}
              />
            </label>
            <label>
              Customer request reference <span aria-hidden="true">*</span>
              <input
                autoComplete="off"
                maxLength={128}
                required
                value={form.customerRequestReference}
                onChange={(event) => updateField("customerRequestReference", event.target.value)}
              />
            </label>

            {form.requestType === "LINK_EXISTING_PARTY" ? (
              <div className="full-row">
                <CustomerLookupInput
                  label="Party ID (UUID)"
                  onChange={(partyId) => updateField("partyId", partyId)}
                  value={form.partyId}
                />
                <small>Party phải tồn tại và thuộc quyền xử lý của chi nhánh; backend sẽ kiểm tra lại.</small>
              </div>
            ) : (
              <>
                <label className="full-row">
                  Tên hiển thị Party <span aria-hidden="true">*</span>
                  <input
                    autoComplete="off"
                    maxLength={200}
                    required
                    value={form.displayName}
                    onChange={(event) => updateField("displayName", event.target.value)}
                  />
                </label>
                <label>
                  Họ <span aria-hidden="true">*</span>
                  <input
                    autoComplete="off"
                    maxLength={120}
                    required
                    value={form.firstName}
                    onChange={(event) => updateField("firstName", event.target.value)}
                  />
                </label>
                <label>
                  Tên <span aria-hidden="true">*</span>
                  <input
                    autoComplete="off"
                    maxLength={120}
                    required
                    value={form.lastName}
                    onChange={(event) => updateField("lastName", event.target.value)}
                  />
                </label>
                <label>
                  Ngày sinh <span aria-hidden="true">*</span>
                  <input
                    required
                    type="date"
                    value={form.dateOfBirth}
                    onChange={(event) => updateField("dateOfBirth", event.target.value)}
                  />
                </label>
                <label>
                  National ID hash (tùy chọn)
                  <input
                    autoComplete="off"
                    maxLength={256}
                    value={form.nationalIdHash}
                    onChange={(event) => updateField("nationalIdHash", event.target.value)}
                  />
                  <small>Chỉ nhập hash đã băm (tối thiểu 32 ký tự), không nhập số giấy tờ gốc.</small>
                </label>
              </>
            )}

            <div className="full-row">
              <label>
                Role ban đầu (tùy chọn)
                <select
                  disabled={roleVersionState.status === "loading"}
                  value={form.initialRoleVersionId}
                  onChange={(event) => updateField("initialRoleVersionId", event.target.value)}
                >
                  <option value="">
                    {roleVersionState.status === "loading"
                      ? "Đang tải danh sách role đã publish…"
                      : "Không gán role ban đầu (mặc định)"}
                  </option>
                  {roleVersionState.status === "ready"
                    ? roleVersionState.items.map((item) => (
                      <option key={item.roleVersionId} value={item.roleVersionId}>
                        {item.roleCode} v{item.version} — {item.displayName} ({item.category})
                      </option>
                    ))
                    : null}
                </select>
              </label>
              {roleVersionState.status === "loading" ? (
                <small>Đang lấy danh sách role version PUBLISHED có đủ quyền ACTIVE…</small>
              ) : null}
              {roleVersionState.status === "ready" && roleVersionState.items.length === 0 ? (
                <small>
                  Hiện chưa có role version PUBLISHED nào có đủ quyền ACTIVE. Bạn vẫn có thể gửi yêu cầu
                  không gán role ban đầu.
                </small>
              ) : null}
              {roleVersionState.status === "ready" && selectedRoleVersion ? (
                <small>
                  Đã chọn: <strong>{selectedRoleVersion.roleCode} v{selectedRoleVersion.version}</strong>{" "}
                  · Mã version: <code>{selectedRoleVersion.roleVersionId}</code>
                </small>
              ) : null}
              {roleVersionState.status === "ready" &&
              roleVersionState.items.length > 0 &&
              !selectedRoleVersion ? (
                <small>
                  Chỉ hiển thị các role version đã PUBLISHED và có tất cả permission ACTIVE.
                </small>
              ) : null}
              {roleVersionState.status === "error" ? (
                <small className="field-error" role="status">
                  Không tải được danh sách role ({describeProvisioningError(
                    roleVersionState.error.error,
                    roleVersionState.error.code,
                  )}). Bạn vẫn có thể gửi yêu cầu không gán role ban đầu.{" "}
                  <button
                    className="link-button"
                    onClick={() => {
                      setRoleVersionState({ status: "loading" });
                      setRoleRefreshKey((value) => value + 1);
                    }}
                    type="button"
                  >
                    Tải lại danh sách role
                  </button>
                </small>
              ) : null}
            </div>
            <label className="full-row">
              Ghi chú (tùy chọn)
              <textarea
                maxLength={500}
                rows={3}
                value={form.note}
                onChange={(event) => updateField("note", event.target.value)}
              />
            </label>
          </div>
          {formError ? <p className="field-error" role="alert">{formError}</p> : null}
          <div className="form-actions">
            <button className="bank-button" disabled={busy} type="submit">
              {busy ? "Đang gửi yêu cầu…" : "Gửi yêu cầu tạo user"}
            </button>
            <button
              className="bank-button secondary"
              disabled={busy}
              onClick={() => {
                setForm(EMPTY_FORM);
                setFormError(null);
                setSubmitError(null);
                attempt.current = null;
              }}
              type="button"
            >
              Xóa biểu mẫu
            </button>
          </div>
        </form>
      </section>

      <section className="bank-panel" aria-labelledby="request-list-title">
        <div className="panel-heading">
          <h2 id="request-list-title">Danh sách yêu cầu của chi nhánh</h2>
          <button
            className="bank-button secondary"
            onClick={() => {
              setListState({ status: "loading" });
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
                setListState({ status: "loading" });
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
          {listState.status === "ready" && listState.branchId ? (
            <p className="muted-note">
              Chi nhánh BFF: <code>{listState.branchId}</code>
            </p>
          ) : null}
        </div>

        {listState.status === "loading" ? (
          <div className="state-box" role="status">Đang tải danh sách yêu cầu…</div>
        ) : null}
        {listState.status === "error" ? (
          <div>
            <ProvisioningErrorNotice error={listState.error} />
            <div className="form-actions" style={{ padding: "0 22px 18px" }}>
              <button
                className="bank-button secondary"
                onClick={() => {
                  setListState({ status: "loading" });
                  setRefreshKey((value) => value + 1);
                }}
                type="button"
              >
                Thử lại
              </button>
            </div>
          </div>
        ) : null}
        {listState.status === "ready" ? (
          <>
            {listState.list.items.length === 0 ? (
              <div className="state-box">Chưa có yêu cầu nào trong phạm vi chi nhánh.</div>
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
                    {listState.list.items.map((item) => (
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
                Trang {listState.list.page + 1} / {totalPages} · Tổng {listState.list.total} yêu cầu
              </span>
              <div className="inline-actions">
                <button
                  className="bank-button secondary"
                  disabled={listState.list.page <= 0}
                  onClick={() => {
                    setListState({ status: "loading" });
                    setPage((value) => Math.max(0, value - 1));
                  }}
                  type="button"
                >
                  Trang trước
                </button>
                <button
                  className="bank-button secondary"
                  disabled={(listState.list.page + 1) * listState.list.size >= listState.list.total}
                  onClick={() => {
                    setListState({ status: "loading" });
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
