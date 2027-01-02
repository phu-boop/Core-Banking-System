"use client";

import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { toast } from "sonner";
import { StatusBadge } from "@corebank/ui/status-badge";
import { CustomerLookupInput } from "./customer-lookup-input";
import {
  accountOpeningErrorMessage,
  accountOpeningStatusLabel,
  accountOpeningStatusTone,
  parseAccountOpeningListResponse,
  parseAccountOpeningResponse,
  requestAccountOpeningBff,
  validateCreateAccountOpeningInput,
} from "@corebank/api-contracts/account-opening";
import type {
  AccountOpeningList,
  AccountOpeningRequest,
  AccountOpeningStatus,
} from "@corebank/api-contracts/account-opening";

const STATUS_OPTIONS: Array<"" | AccountOpeningStatus> = [
  "",
  "PENDING_APPROVAL",
  "COMPLETED",
  "REJECTED",
  "CANCELLED",
];

type FormState = {
  partyId: string;
  accountNumber: string;
  kycReference: string;
  customerRequestReference: string;
  note: string;
};

const EMPTY_FORM: FormState = {
  partyId: "",
  accountNumber: "",
  kycReference: "",
  customerRequestReference: "",
  note: "",
};

type ListState =
  | { status: "loading" }
  | { status: "ready"; branchId: string | null; list: AccountOpeningList }
  | { status: "error"; message: string; correlationId?: string };

function formatDate(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

export function AccountOpeningWorkspace() {
  const [form, setForm] = useState<FormState>(EMPTY_FORM);
  const [busy, setBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const [created, setCreated] = useState<AccountOpeningRequest | null>(null);
  const [statusFilter, setStatusFilter] = useState<"" | AccountOpeningStatus>("");
  const [refreshKey, setRefreshKey] = useState(0);
  const [listState, setListState] = useState<ListState>({ status: "loading" });
  const idempotencyRef = useRef<{ fingerprint: string; key: string } | null>(null);
  const [cancellingRequestId, setCancellingRequestId] = useState<string | null>(null);
  const cancellationKeys = useRef<Record<string, string>>({});

  useEffect(() => {
    let active = true;
    const params = new URLSearchParams({ page: "0", size: "20" });
    if (statusFilter) params.set("status", statusFilter);

    void requestAccountOpeningBff(`/api/account-opening/requests?${params.toString()}`)
      .then((result) => {
        if (!active) return;
        if (!result.ok) {
          setListState({
            status: "error",
            message: accountOpeningErrorMessage(result.problem?.code, result.error),
            correlationId: result.problem?.correlationId,
          });
          return;
        }
        const parsed = parseAccountOpeningListResponse(result.payload);
        if (!parsed) {
          setListState({
            status: "error",
            message: "Phản hồi danh sách không hợp lệ từ dịch vụ.",
          });
          return;
        }
        const branchId = typeof result.payload === "object" && result.payload !== null
          && typeof (result.payload as { branchId?: unknown }).branchId === "string"
          ? (result.payload as { branchId: string }).branchId
          : null;
        setListState({ status: "ready", branchId, list: parsed });
      })
      .catch((cause: unknown) => {
        if (!active) return;
        if (cause instanceof TypeError) {
          setListState({
            status: "error",
            message: "Account Service tạm thời không khả dụng.",
          });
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

    const candidate: Record<string, unknown> = {
      partyId: form.partyId,
      accountNumber: form.accountNumber,
      kycReference: form.kycReference,
      customerRequestReference: form.customerRequestReference,
    };
    if (form.note.trim()) candidate.note = form.note;

    const validated = validateCreateAccountOpeningInput(candidate);
    if (!validated) {
      setFormError(
        "Vui lòng nhập Party ID (UUID hợp lệ), số tài khoản (6–34 ký tự chữ/số/gạch ngang), KYC reference và mã đề nghị khách hàng.",
      );
      return;
    }

    const fingerprint = JSON.stringify(validated);
    if (!idempotencyRef.current || idempotencyRef.current.fingerprint !== fingerprint) {
      idempotencyRef.current = { fingerprint, key: crypto.randomUUID() };
    }

    setFormError(null);
    setBusy(true);
    try {
      const result = await requestAccountOpeningBff("/api/account-opening/requests", {
        method: "POST",
        body: validated,
        idempotencyKey: idempotencyRef.current.key,
      });
      if (!result.ok) {
        const message = accountOpeningErrorMessage(result.problem?.code, result.error);
        setFormError(message);
        toast.error(message, {
          description: result.problem?.correlationId
            ? `Mã tra cứu: ${result.problem.correlationId}`
            : undefined,
        });
        return;
      }
      const rawRequest = (result.payload as { request?: unknown } | null)?.request;
      const request = parseAccountOpeningResponse(rawRequest);
      if (!request) {
        setFormError("Phản hồi tạo yêu cầu không hợp lệ.");
        return;
      }
      setCreated(request);
      setForm(EMPTY_FORM);
      idempotencyRef.current = null;
      toast.success("Đã tạo yêu cầu mở tài khoản (chờ phê duyệt).");
      setRefreshKey((k) => k + 1);
    } finally {
      setBusy(false);
    }
  }

  async function handleCancel(requestId: string) {
    if (cancellingRequestId) return;
    if (!window.confirm("Bạn có chắc muốn hủy yêu cầu mở tài khoản đang chờ duyệt này?")) return;

    setCancellingRequestId(requestId);
    cancellationKeys.current[requestId] ??= crypto.randomUUID();
    try {
      const result = await requestAccountOpeningBff(
        `/api/account-opening/requests/${requestId}`,
        { method: "POST", idempotencyKey: cancellationKeys.current[requestId] },
      );
      if (!result.ok) {
        const message = accountOpeningErrorMessage(result.problem?.code, result.error);
        setFormError(message);
        toast.error(message, {
          description: result.problem?.correlationId
            ? `Mã tra cứu: ${result.problem.correlationId}`
            : undefined,
        });
        return;
      }
      const rawRequest = (result.payload as { request?: unknown } | null)?.request;
      const updated = parseAccountOpeningResponse(rawRequest);
      if (!updated) {
        setFormError("Phản hồi hủy yêu cầu không hợp lệ.");
        return;
      }
      delete cancellationKeys.current[requestId];
      toast.success("Đã hủy yêu cầu mở tài khoản.");
      setRefreshKey((k) => k + 1);
    } finally {
      setCancellingRequestId(null);
    }
  }

  return (
    <div className="panel-stack">
      <section className="content-panel" aria-labelledby="open-account-form-title">
        <div className="section-heading">
          <div>
            <h2 id="open-account-form-title">Khởi tạo yêu cầu mở tài khoản</h2>
            <p className="muted-note">
              Chỉ tạo yêu cầu <code>PENDING_APPROVAL</code> (PAYMENT / VND / INDIVIDUAL). Tài khoản chỉ được tạo sau khi
              Branch Manager phê duyệt theo nguyên tắc maker-checker.
            </p>
          </div>
        </div>

        <form className="bank-form" onSubmit={(e) => void handleSubmit(e)} noValidate>
          <CustomerLookupInput
            onChange={(partyId) => setForm((prev) => ({ ...prev, partyId }))}
            value={form.partyId}
          />
          <label>
            Số tài khoản đề xuất (6–34 ký tự) <span aria-hidden="true">*</span>
            <input
              required
              value={form.accountNumber}
              onChange={(e) => setForm((prev) => ({ ...prev, accountNumber: e.target.value }))}
              placeholder="0123456789"
            />
          </label>
          <label>
            KYC Reference <span aria-hidden="true">*</span>
            <input
              required
              value={form.kycReference}
              onChange={(e) => setForm((prev) => ({ ...prev, kycReference: e.target.value }))}
              placeholder="KYC-2026-000123"
            />
          </label>
          <label>
            Mã đề nghị khách hàng (Customer Request Reference) <span aria-hidden="true">*</span>
            <input
              required
              value={form.customerRequestReference}
              onChange={(e) => setForm((prev) => ({ ...prev, customerRequestReference: e.target.value }))}
              placeholder="REQ-2026-000123"
            />
          </label>
          <label>
            Ghi chú
            <textarea
              maxLength={500}
              value={form.note}
              onChange={(e) => setForm((prev) => ({ ...prev, note: e.target.value }))}
              placeholder="Khách mở thêm tài khoản thanh toán VND"
            />
          </label>

          {formError ? <p className="field-error" role="alert">{formError}</p> : null}

          <div className="form-actions">
            <button className="bank-button" disabled={busy} type="submit">
              {busy ? "Đang gửi yêu cầu…" : "Gửi yêu cầu mở tài khoản"}
            </button>
          </div>
        </form>

        {created ? (
          <div className="state-box" role="status">
            <strong>Đã tạo yêu cầu {created.requestId}</strong>
            <p>
              Số tài khoản: <code>{created.maskedAccountNumber}</code> · Trạng thái:{" "}
              <StatusBadge tone={accountOpeningStatusTone(created.status)}>
                {accountOpeningStatusLabel(created.status)}
              </StatusBadge>
            </p>
          </div>
        ) : null}
      </section>

      <section className="content-panel" aria-labelledby="open-account-list-title">
        <div className="section-heading">
          <div>
            <h2 id="open-account-list-title">Danh sách yêu cầu trong chi nhánh</h2>
            <p className="muted-note">Số tài khoản luôn được che (chỉ hiện 4 ký tự cuối).</p>
          </div>
          <div className="form-actions">
            <select
              aria-label="Lọc trạng thái"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value as "" | AccountOpeningStatus)}
            >
              {STATUS_OPTIONS.map((opt) => (
                <option key={opt || "ALL"} value={opt}>
                  {opt ? accountOpeningStatusLabel(opt) : "Tất cả trạng thái"}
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
          <p className="muted-note">Chưa có yêu cầu mở tài khoản nào trong chi nhánh.</p>
        ) : null}
        {listState.status === "ready" && listState.list.items.length > 0 ? (
          <div className="table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Request ID</th>
                  <th>Party ID</th>
                  <th>Số TK (masked)</th>
                  <th>KYC Ref</th>
                  <th>Trạng thái</th>
                  <th>Account ID</th>
                  <th>Ngày tạo</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {listState.list.items.map((item) => (
                  <tr key={item.requestId}>
                    <td><code>{item.requestId.slice(0, 8)}…</code></td>
                    <td><code>{item.partyId.slice(0, 8)}…</code></td>
                    <td><code>{item.maskedAccountNumber}</code></td>
                    <td>{item.kycReference}</td>
                    <td>
                      <StatusBadge tone={accountOpeningStatusTone(item.status)}>
                        {accountOpeningStatusLabel(item.status)}
                      </StatusBadge>
                    </td>
                    <td>{item.accountId ? <code>{item.accountId.slice(0, 8)}…</code> : "—"}</td>
                    <td>{formatDate(item.createdAt)}</td>
                    <td>
                      {item.status === "PENDING_APPROVAL" ? (
                        <button
                          className="bank-button secondary"
                          disabled={cancellingRequestId !== null}
                          onClick={() => void handleCancel(item.requestId)}
                          type="button"
                        >
                          {cancellingRequestId === item.requestId ? "Đang hủy…" : "Hủy"}
                        </button>
                      ) : (
                        "—"
                      )}
                    </td>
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
