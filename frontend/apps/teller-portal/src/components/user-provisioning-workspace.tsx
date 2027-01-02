"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { DateOfBirthPicker } from "@corebank/ui/date-of-birth-picker";
import { FieldHint } from "@corebank/ui/field-hint";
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
import {
  buildCreatePayload,
  getOrCreateProvisioningAttempt,
} from "@/lib/user-provisioning-form.mjs";
import type {
  ProvisioningAttempt,
  ProvisioningFormValues,
} from "@/lib/user-provisioning-form.mjs";

const STATUS_FILTERS = [
  "PENDING_APPROVAL",
  "APPROVED",
  "PARTIAL",
  "READY_TO_ACTIVATE",
  "COMPLETED",
  "REJECTED",
  "CANCELLED",
] as const;

const EMPTY_FORM: ProvisioningFormValues = {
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
  const [form, setForm] = useState<ProvisioningFormValues>(EMPTY_FORM);
  const [formError, setFormError] = useState<string | null>(null);
  const [submitError, setSubmitError] = useState<ProvisioningErrorState | null>(null);
  const [created, setCreated] = useState<ProvisioningRequest | null>(null);
  const [busy, setBusy] = useState(false);
  const attempt = useRef<ProvisioningAttempt | null>(null);

  const [statusFilter, setStatusFilter] = useState("");
  const [page, setPage] = useState(0);
  const [activeTab, setActiveTab] = useState<"list" | "create">("list");
  const [advancedOpen, setAdvancedOpen] = useState(false);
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

  function updateField<K extends keyof ProvisioningFormValues>(
    key: K,
    value: ProvisioningFormValues[K],
  ) {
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
    attempt.current = getOrCreateProvisioningAttempt(
      attempt.current,
      fingerprint,
      () => crypto.randomUUID(),
    );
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
    <div className="up-workspace">
      <div className="up-tabs" role="tablist" aria-label="Chế độ xem yêu cầu user">
        <button
          id="up-tab-list"
          type="button"
          role="tab"
          aria-selected={activeTab === "list"}
          aria-controls="up-tabpanel-list"
          className={`up-tab${activeTab === "list" ? " is-active" : ""}`}
          onClick={() => setActiveTab("list")}
        >
          <span>Danh sách yêu cầu</span>
          {listState.status === "ready" ? (
            <span className="up-tab-count">{listState.list.total}</span>
          ) : null}
        </button>
        <button
          id="up-tab-create"
          type="button"
          role="tab"
          aria-selected={activeTab === "create"}
          aria-controls="up-tabpanel-create"
          className={`up-tab${activeTab === "create" ? " is-active" : ""}`}
          onClick={() => setActiveTab("create")}
        >
          <span>+ Lập yêu cầu mới</span>
        </button>
      </div>

      {activeTab === "create" ? (
      <section
        id="up-tabpanel-create"
        role="tabpanel"
        aria-labelledby="up-tab-create"
        className="bank-panel"
      >
        <div className="up-panel-head">
          <div>
            <h2 id="create-request-title">Lập yêu cầu tạo user mới</h2>
            <p>
              Yêu cầu ở trạng thái <strong>chờ duyệt</strong>. Hồ sơ Party và tài khoản Keycloak chỉ được tạo sau khi
              Branch Manager phê duyệt và IAM Operator thực thi.
            </p>
          </div>
          <StatusBadge tone="warning">NEW REQUEST</StatusBadge>
        </div>

        {submitError ? <ProvisioningErrorNotice error={submitError} /> : null}
        {created ? (
          <div className="up-success-banner" role="status">
            <div>
              <strong>Đã gửi yêu cầu tạo user thành công</strong>
              <p>
                Mã yêu cầu:{" "}
                <Link className="link-button" href={`/user-provisioning/${created.requestId}`}>
                  <code>{created.requestId}</code>
                </Link>
              </p>
              <p className="muted-note">
                {created.username} · {created.email}
              </p>
            </div>
            <StatusBadge tone={provisioningStatusTone(created.status)}>
              {provisioningStatusLabel(created.status)}
            </StatusBadge>
          </div>
        ) : null}

        <form
          aria-busy={busy}
          className="up-form"
          onSubmit={(event) => void submitCreate(event)}
          noValidate
        >
          <fieldset
            disabled={busy}
            style={{ border: 0, margin: 0, minWidth: 0, padding: 0, display: "grid", gap: 18 }}
          >
            <div className="up-mode-grid" role="group" aria-label="Loại yêu cầu">
              <button
                type="button"
                className={`up-mode-card${form.requestType === "NEW_CUSTOMER" ? " is-active" : ""}`}
                aria-pressed={form.requestType === "NEW_CUSTOMER"}
                onClick={() => updateField("requestType", "NEW_CUSTOMER")}
              >
                <strong>Khách hàng mới</strong>
                <span>Tạo hồ sơ Party cá nhân mới kèm tài khoản đăng nhập Keycloak.</span>
                <span className="up-mode-tag">NEW_CUSTOMER</span>
              </button>
              <button
                type="button"
                className={`up-mode-card${form.requestType === "LINK_EXISTING_PARTY" ? " is-active" : ""}`}
                aria-pressed={form.requestType === "LINK_EXISTING_PARTY"}
                onClick={() => updateField("requestType", "LINK_EXISTING_PARTY")}
              >
                <strong>Liên kết Party có sẵn</strong>
                <span>Gắn tài khoản đăng nhập mới vào hồ sơ khách hàng đã tồn tại.</span>
                <span className="up-mode-tag">LINK_EXISTING_PARTY</span>
              </button>
            </div>

            <div className="up-section">
              <div className="up-section-head">
                <span className="up-step-num" aria-hidden="true">1</span>
                <div>
                  <h3>Tài khoản đăng nhập</h3>
                  <p>Thông tin định danh dùng để đăng nhập Internet Banking qua Keycloak.</p>
                </div>
              </div>
              <div className="up-grid-2">
                <label className="up-field">
                  <span>
                    Username <span className="up-req" aria-hidden="true">*</span>
                  </span>
                  <input
                    autoComplete="off"
                    maxLength={255}
                    placeholder="vd: nguyenvana"
                    required
                    value={form.username}
                    onChange={(event) => updateField("username", event.target.value)}
                  />
                </label>
                <label className="up-field">
                  <span>
                    Email <span className="up-req" aria-hidden="true">*</span>
                  </span>
                  <input
                    autoComplete="off"
                    maxLength={320}
                    placeholder="vd: khachhang@example.com"
                    required
                    type="email"
                    value={form.email}
                    onChange={(event) => updateField("email", event.target.value)}
                  />
                </label>
              </div>
            </div>

            <div className="up-section">
              <div className="up-section-head">
                <span className="up-step-num" aria-hidden="true">2</span>
                <div>
                  <h3>Hồ sơ khách hàng (Party)</h3>
                  <p>
                    {form.requestType === "LINK_EXISTING_PARTY"
                      ? "Tìm và chọn hồ sơ Party ACTIVE thuộc phạm vi chi nhánh."
                      : "Thông tin cơ bản dùng để khởi tạo hồ sơ khách hàng cá nhân."}
                  </p>
                </div>
              </div>
              {form.requestType === "LINK_EXISTING_PARTY" ? (
                <div className="up-field">
                  <CustomerLookupInput
                    label="Party ID (UUID)"
                    onChange={(partyId) => updateField("partyId", partyId)}
                    value={form.partyId}
                  />
                  <span className="up-hint-line">
                    Party phải tồn tại và thuộc quyền xử lý của chi nhánh; backend sẽ kiểm tra lại.
                  </span>
                </div>
              ) : (
                <div style={{ display: "grid", gap: 14 }}>
                  <div className="up-grid-2">
                    <label className="up-field up-full">
                      <span className="field-label-inline">
                        <span>
                          Tên hiển thị Party <span className="up-req" aria-hidden="true">*</span>
                        </span>
                        <FieldHint
                          tone="info"
                          label="Giải thích Tên hiển thị Party"
                          text="Họ tên đầy đủ của khách hàng hiển thị khi tra cứu hồ sơ và mở tài khoản (khác với username đăng nhập)."
                          example="Nguyen Van A"
                        />
                      </span>
                      <input
                        autoComplete="off"
                        maxLength={200}
                        placeholder="vd: Nguyen Van A"
                        required
                        value={form.displayName}
                        onChange={(event) => updateField("displayName", event.target.value)}
                      />
                    </label>
                  </div>
                  <div className="up-grid-3">
                    <label className="up-field">
                      <span>
                        Họ <span className="up-req" aria-hidden="true">*</span>
                      </span>
                      <input
                        autoComplete="off"
                        maxLength={120}
                        placeholder="vd: Nguyen"
                        required
                        value={form.firstName}
                        onChange={(event) => updateField("firstName", event.target.value)}
                      />
                    </label>
                    <label className="up-field">
                      <span>
                        Tên <span className="up-req" aria-hidden="true">*</span>
                      </span>
                      <input
                        autoComplete="off"
                        maxLength={120}
                        placeholder="vd: Van A"
                        required
                        value={form.lastName}
                        onChange={(event) => updateField("lastName", event.target.value)}
                      />
                    </label>
                    <div className="up-field">
                      <label htmlFor="provisioning-date-of-birth">
                        Ngày sinh <span className="up-req" aria-hidden="true">*</span>
                      </label>
                      <DateOfBirthPicker
                        id="provisioning-date-of-birth"
                        onChange={(value) => updateField("dateOfBirth", value)}
                        value={form.dateOfBirth}
                      />
                    </div>
                  </div>
                  <label className="up-field">
                    <span className="field-label-inline">
                      <span>National ID hash (tùy chọn)</span>
                      <FieldHint
                        tone="info"
                        label="Giải thích National ID hash"
                        text="Chỉ nhập chuỗi hash đã băm (tối thiểu 32 ký tự). Tuyệt đối không nhập số CCCD/CMND gốc."
                      />
                    </span>
                    <input
                      autoComplete="off"
                      maxLength={256}
                      placeholder="Chuỗi SHA-256 hash (để trống nếu chưa có)"
                      value={form.nationalIdHash}
                      onChange={(event) => updateField("nationalIdHash", event.target.value)}
                    />
                  </label>
                </div>
              )}
            </div>

            <div className="up-section">
              <div className="up-section-head">
                <span className="up-step-num" aria-hidden="true">3</span>
                <div>
                  <h3>Mã tham chiếu đối soát &amp; xác minh</h3>
                  <p>Phục vụ kiểm tra maker-checker, chống lập trùng và lưu vết audit.</p>
                </div>
              </div>
              <div className="up-grid-2">
                <label className="up-field">
                  <span className="field-label-inline">
                    <span>
                      KYC reference <span className="up-req" aria-hidden="true">*</span>
                    </span>
                    <FieldHint
                      tone="danger"
                      badge="Chưa tích hợp"
                      label="Giải thích KYC reference"
                      text="Chưa tích hợp hệ thống eKYC/DMS thật. Hiện chỉ lưu mã tham chiếu để đối soát và kiểm toán (tối đa 128 ký tự)."
                      example="KYC-HCM001-20270103-001"
                    />
                  </span>
                  <input
                    autoComplete="off"
                    maxLength={128}
                    placeholder="vd: KYC-HCM001-20270103-001"
                    required
                    value={form.kycReference}
                    onChange={(event) => updateField("kycReference", event.target.value)}
                  />
                </label>
                <label className="up-field">
                  <span className="field-label-inline">
                    <span>
                      Customer request reference <span className="up-req" aria-hidden="true">*</span>
                    </span>
                    <FieldHint
                      tone="danger"
                      badge="Chưa tích hợp"
                      label="Giải thích Customer request reference"
                      text="Chưa tích hợp hệ thống CRM/phiếu yêu cầu điện tử. Hiện nhập mã phiếu không trùng (tối đa 128 ký tự) để chống tạo trùng."
                      example="REQ-HCM001-20270103-001"
                    />
                  </span>
                  <input
                    autoComplete="off"
                    maxLength={128}
                    placeholder="vd: REQ-HCM001-20270103-001"
                    required
                    value={form.customerRequestReference}
                    onChange={(event) => updateField("customerRequestReference", event.target.value)}
                  />
                </label>
              </div>
            </div>

            <div className="up-section">
              <button
                type="button"
                className="up-section-toggle"
                aria-expanded={advancedOpen}
                onClick={() => setAdvancedOpen((prev) => !prev)}
              >
                <span className="up-section-toggle-left">
                  <span className="up-step-num" aria-hidden="true">4</span>
                  <span>
                    <h3 style={{ margin: 0, fontSize: 14, color: "var(--bank-ink)" }}>
                      Phân quyền ban đầu &amp; ghi chú (tùy chọn)
                    </h3>
                    <span style={{ display: "block", marginTop: 2, fontSize: 12, color: "var(--bank-muted)" }}>
                      {selectedRoleVersion
                        ? `Đang chọn: ${selectedRoleVersion.roleCode} v${selectedRoleVersion.version}`
                        : "Không bắt buộc — bấm để mở nếu cần gán role hoặc ghi chú."}
                    </span>
                  </span>
                </span>
                <span className="up-section-toggle-chevron">
                  {advancedOpen ? "Thu gọn ▲" : "Mở rộng ▼"}
                </span>
              </button>
              {advancedOpen ? (
                <>
              <div className="up-field" style={{ paddingTop: 10, borderTop: "1px solid #e6edf2" }}>
                <label className="up-field">
                  <span>Role ban đầu (tùy chọn)</span>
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
                  <span className="up-hint-line">Đang lấy danh sách role version PUBLISHED có đủ quyền ACTIVE…</span>
                ) : null}
                {roleVersionState.status === "ready" && roleVersionState.items.length === 0 ? (
                  <span className="up-hint-line">
                    Hiện chưa có role version PUBLISHED nào có đủ quyền ACTIVE. Bạn vẫn có thể gửi yêu cầu
                    không gán role ban đầu.
                  </span>
                ) : null}
                {roleVersionState.status === "ready" && selectedRoleVersion ? (
                  <div className="up-role-chip">
                    <span>
                      Đã chọn: <strong>{selectedRoleVersion.roleCode} v{selectedRoleVersion.version}</strong>
                    </span>
                    <code>{selectedRoleVersion.roleVersionId}</code>
                  </div>
                ) : null}
                {roleVersionState.status === "ready" &&
                roleVersionState.items.length > 0 &&
                !selectedRoleVersion ? (
                  <span className="up-hint-line">
                    Chỉ hiển thị các role version đã PUBLISHED và có tất cả permission ACTIVE.
                  </span>
                ) : null}
                {roleVersionState.status === "error" ? (
                  <span className="field-error" role="status">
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
                  </span>
                ) : null}
              </div>

              <label className="up-field">
                <span>Ghi chú cho cấp duyệt (tùy chọn)</span>
                <textarea
                  maxLength={500}
                  placeholder="Ghi chú thêm cho Branch Manager khi xem xét phê duyệt…"
                  rows={3}
                  value={form.note}
                  onChange={(event) => updateField("note", event.target.value)}
                />
              </label>
                </>
              ) : null}
            </div>

            {formError ? <p className="field-error" role="alert">{formError}</p> : null}

            <div className="up-actions-bar">
              <div className="up-actions-left">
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
              <span className="up-required-note">
                Các trường có dấu <span className="up-req">*</span> là bắt buộc.
              </span>
            </div>
          </fieldset>
        </form>
      </section>
      ) : null}

      {activeTab === "list" ? (
      <section
        id="up-tabpanel-list"
        role="tabpanel"
        aria-labelledby="up-tab-list"
        className="bank-panel"
      >
        <div className="up-panel-head">
          <div>
            <h2 id="request-list-title">Danh sách yêu cầu của chi nhánh</h2>
            {listState.status === "ready" && listState.branchId ? (
              <p>
                Phạm vi chi nhánh BFF: <code>{listState.branchId}</code>
              </p>
            ) : (
              <p>Theo dõi trạng thái các yêu cầu tạo user đã lập trong chi nhánh.</p>
            )}
          </div>
          <div className="up-panel-head-actions">
            {listState.status === "ready" ? (
              <span className="up-count-pill">{listState.list.total} yêu cầu</span>
            ) : null}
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
        </div>

        <div className="up-list-toolbar">
          <label>
            <span>Lọc trạng thái</span>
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
        </div>

        {listState.status === "loading" ? (
          <div className="state-box" role="status">Đang tải danh sách yêu cầu…</div>
        ) : null}
        {listState.status === "error" ? (
          <div>
            <ProvisioningErrorNotice error={listState.error} />
            <div className="form-actions" style={{ padding: "0 24px 18px" }}>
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
                <table className="data-table up-table">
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
                        <td><strong>{item.username}</strong></td>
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
      ) : null}
    </div>
  );
}
