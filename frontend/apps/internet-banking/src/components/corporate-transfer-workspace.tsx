"use client";

import Link from "next/link";
import { useEffect, useState, type FormEvent } from "react";
import {
  corporateTransferErrorMessage,
  corporateTransferStatusLabel,
  corporateTransferStatusTone,
  isTransferUuid,
  parseCorporateTransfer,
  requestCorporateTransferBff,
  validateCorporateTransferInput,
  type CorporateTransferOperationType,
  type CorporateTransferRecord,
} from "@corebank/api-contracts/corporate-transfer";
import { StatusBadge } from "@corebank/ui/status-badge";

type SavedBeneficiary = {
  beneficiaryId: string;
  nickname: string;
  beneficiaryType: "INTERNAL" | "INTERBANK";
  destinationReference: string;
  bankCode: string | null;
};

type FeeQuote = {
  feeAmount: number;
  totalDebitAmount: number;
  maxPerTxnAmount: number;
  withinPerTxnLimit: boolean;
};

function generateIdempotencyKey() {
  return typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
    ? `corp-trf-${crypto.randomUUID()}`
    : `corp-trf-${Date.now()}`;
}

function formatTimestamp(value: string) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString("vi-VN");
}

export function CorporateTransferWorkspace() {
  const [organizationId, setOrganizationId] = useState("");
  const [operationType, setOperationType] = useState<CorporateTransferOperationType>("INTERBANK");
  const [operationReference, setOperationReference] = useState("");
  const [amount, setAmount] = useState("");
  const [currency, setCurrency] = useState("VND");
  const [pendingKey, setPendingKey] = useState<{ fingerprint: string; key: string } | null>(() => {
    if (typeof window === "undefined") return null;
    try {
      const saved = window.sessionStorage.getItem("cb:pending-corp-transfer");
      if (!saved) return null;
      const parsed = JSON.parse(saved) as { fingerprint?: string; key?: string };
      return typeof parsed.fingerprint === "string" && typeof parsed.key === "string"
        ? { fingerprint: parsed.fingerprint, key: parsed.key }
        : null;
    } catch {
      return null;
    }
  });
  const [listOrgId, setListOrgId] = useState("");
  const [beneficiaries, setBeneficiaries] = useState<SavedBeneficiary[]>([]);
  const [myOrgs, setMyOrgs] = useState<{ organizationId: string; name?: string }[]>([]);
  const [feeQuote, setFeeQuote] = useState<FeeQuote | null>(null);

  useEffect(() => {
    let active = true;
    void fetch("/api/corporate/organizations/current", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active || !response.ok) return;
        const data = (await response.json()) as { items?: { organizationId: string; name?: string }[] };
        if (active && Array.isArray(data.items) && data.items.length > 0) {
          setMyOrgs(data.items);
          setOrganizationId((prev) => prev || data.items![0].organizationId);
          setListOrgId((prev) => prev || data.items![0].organizationId);
        }
      })
      .catch(() => {
        // Non-blocking quick-pick; manual UUID input still works.
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    const valid = /^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/.test(amount.trim()) && Number(amount.trim()) > 0;
    const isVnd = operationType === "INTERBANK" || currency === "VND";
    if (!valid || !isVnd) return;
    let active = true;
    const timer = setTimeout(() => {
      const query = new URLSearchParams({ operationType, amount: amount.trim() }).toString();
      void fetch(`/api/transfers/policies/quote?${query}`, { cache: "no-store" })
        .then(async (response) => {
          if (!active || !response.ok) return;
          const data = (await response.json()) as FeeQuote;
          if (active && typeof data.feeAmount === "number") setFeeQuote(data);
        })
        .catch(() => {
          // Non-blocking fee quote preview.
        });
    }, 300);
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [amount, operationType, currency]);

  useEffect(() => {
    let active = true;
    void fetch("/api/beneficiaries", { headers: { Accept: "application/json" }, cache: "no-store" })
      .then(async (response) => {
        if (!active || !response.ok) return;
        const data = (await response.json()) as { items?: SavedBeneficiary[] };
        if (active && Array.isArray(data.items)) {
          setBeneficiaries(data.items);
        }
      })
      .catch(() => {
        // Non-blocking quick-pick helper.
      });
    return () => {
      active = false;
    };
  }, []);

  const [lookupId, setLookupId] = useState("");
  const [listStatus, setListStatus] = useState("");
  const [orgTransfers, setOrgTransfers] = useState<CorporateTransferRecord[] | null>(null);
  const [orgTotal, setOrgTotal] = useState(0);
  const [transfer, setTransfer] = useState<CorporateTransferRecord | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    setNotice(null);

    const validated = validateCorporateTransferInput({
      organizationId: organizationId.trim(),
      operationType,
      operationReference,
      amount,
      currency: operationType === "INTERBANK" ? "VND" : currency,
    });
    if (!validated) {
      setError(corporateTransferErrorMessage(undefined, "validation_failed"));
      return;
    }

    const fingerprint = JSON.stringify(validated);
    const idempotencyKey =
      pendingKey?.fingerprint === fingerprint ? pendingKey.key : generateIdempotencyKey();
    setPendingKey({ fingerprint, key: idempotencyKey });
    try { window.sessionStorage.setItem("cb:pending-corp-transfer", JSON.stringify({ fingerprint, key: idempotencyKey })); } catch { /* ignore */ }

    setBusy(true);
    const result = await requestCorporateTransferBff("/api/transfers/corporate", {
      method: "POST",
      body: validated,
      idempotencyKey,
    });
    setBusy(false);

    if (!result.ok) {
      if (result.status !== 503) {
        setPendingKey(null);
        try { window.sessionStorage.removeItem("cb:pending-corp-transfer"); } catch { /* ignore */ }
      }
      setError(corporateTransferErrorMessage(result.problem?.code, result.error, result.problem?.detail));
      return;
    }

    const parsed = parseCorporateTransfer(result.payload);
    if (!parsed) {
      setError(corporateTransferErrorMessage(undefined, "invalid_response"));
      return;
    }
    setPendingKey(null);
    try { window.sessionStorage.removeItem("cb:pending-corp-transfer"); } catch { /* ignore */ }
    setTransfer(parsed);
    setLookupId(parsed.transferId);
    setNotice(`Đã ghi nhận giao dịch ${parsed.transferId} (trạng thái: ${corporateTransferStatusLabel(parsed.status)}).`);
  }

  async function handleLookup(event: FormEvent) {
    event.preventDefault();
    setError(null);
    setNotice(null);
    const trimmed = lookupId.trim();
    if (!isTransferUuid(trimmed)) {
      setError("Transfer ID phải là UUID hợp lệ.");
      return;
    }
    setBusy(true);
    const result = await requestCorporateTransferBff(`/api/transfers/corporate/${trimmed}`);
    setBusy(false);
    if (!result.ok) {
      setError(corporateTransferErrorMessage(result.problem?.code, result.error, result.problem?.detail));
      return;
    }
    const parsed = parseCorporateTransfer(result.payload);
    if (!parsed) {
      setError(corporateTransferErrorMessage(undefined, "invalid_response"));
      return;
    }
    setTransfer(parsed);
  }

  async function handleListByOrg(event: FormEvent) {
    event.preventDefault();
    setError(null);
    setNotice(null);
    const trimmed = listOrgId.trim();
    if (!isTransferUuid(trimmed)) {
      setError("Organization ID phải là UUID hợp lệ.");
      return;
    }
    const params = new URLSearchParams({ organizationId: trimmed, page: "0", size: "20" });
    if (listStatus) params.set("status", listStatus);
    setBusy(true);
    const result = await requestCorporateTransferBff(`/api/transfers/corporate?${params.toString()}`);
    setBusy(false);
    if (!result.ok) {
      setError(corporateTransferErrorMessage(result.problem?.code, result.error, result.problem?.detail));
      return;
    }
    const data = result.payload as { items?: CorporateTransferRecord[]; total?: number };
    setOrgTransfers(Array.isArray(data.items) ? data.items : []);
    setOrgTotal(typeof data.total === "number" ? data.total : 0);
  }

  async function handleAction(kind: "approval" | "payment" | "execute" | "cancel") {
    if (!transfer) return;
    if (kind === "cancel" && !window.confirm(`Xác nhận hủy giao dịch ${transfer.transferId}?`)) {
      return;
    }
    setError(null);
    setNotice(null);
    setBusy(true);
    const path =
      kind === "approval" || kind === "payment"
        ? `/api/transfers/corporate/${transfer.transferId}/${kind}/refresh`
        : `/api/transfers/corporate/${transfer.transferId}/${kind}`;
    const result = await requestCorporateTransferBff(path, { method: "POST" });
    setBusy(false);
    if (!result.ok) {
      setError(corporateTransferErrorMessage(result.problem?.code, result.error, result.problem?.detail));
      return;
    }
    const parsed = parseCorporateTransfer(result.payload);
    if (!parsed) {
      setError(corporateTransferErrorMessage(undefined, "invalid_response"));
      return;
    }
    setTransfer(parsed);
    setNotice(
      kind === "approval"
        ? "Đã làm mới trạng thái phê duyệt doanh nghiệp."
        : kind === "payment"
          ? "Đã làm mới trạng thái thanh toán liên ngân hàng."
          : kind === "execute"
            ? `Đã gửi yêu cầu thực thi giao dịch (trạng thái: ${corporateTransferStatusLabel(parsed.status)}).`
            : `Đã hủy giao dịch (trạng thái: ${corporateTransferStatusLabel(parsed.status)}).`,
    );
  }

  return (
    <div style={{ display: "grid", gap: "1.25rem" }}>
      <section className="panel" aria-labelledby="corp-submit-heading">
        <div className="panel-header">
          <div>
            <h2 id="corp-submit-heading">Khởi tạo chuyển khoản Doanh nghiệp / Liên ngân hàng</h2>
            <p className="muted">
              Yêu cầu quyền <code>transfer:submit</code> hoặc <code>approval-request:submit</code> trên đúng <code>ORGANIZATION</code>.
              Chuyển khoản <code>INTERBANK</code> chỉ hỗ trợ <strong>VND</strong>.
            </p>
          </div>
        </div>
        <form onSubmit={handleSubmit} className="bank-form">
          <div style={{ display: "grid", gap: "0.9rem", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))" }}>
            <label className="form-field">
              <span>Organization ID (UUID)</span>
              {myOrgs.length > 0 ? (
                <select
                  className="bank-input"
                  value={myOrgs.some((o) => o.organizationId === organizationId) ? organizationId : ""}
                  onChange={(e) => {
                    if (e.target.value) {
                      setOrganizationId(e.target.value);
                      setListOrgId(e.target.value);
                    }
                  }}
                  style={{ marginBottom: "0.35rem" }}
                >
                  <option value="">— Chọn tổ chức của bạn —</option>
                  {myOrgs.map((org) => (
                    <option key={org.organizationId} value={org.organizationId}>
                      {org.name ?? "Doanh nghiệp"} ({org.organizationId.slice(0, 8)}…)
                    </option>
                  ))}
                </select>
              ) : null}
              <input
                className="bank-input"
                value={organizationId}
                onChange={(e) => setOrganizationId(e.target.value)}
                placeholder="UUID tổ chức"
                required
              />
              <small className="muted"><Link href="/corporate/organization">Xem tổ chức & mandates của tôi</Link></small>
            </label>
            <label className="form-field">
              <span>Loại giao dịch</span>
              <select
                className="bank-input"
                value={operationType}
                onChange={(e) => {
                  const next = e.target.value as CorporateTransferOperationType;
                  setOperationType(next);
                  if (next === "INTERBANK") setCurrency("VND");
                }}
              >
                <option value="INTERBANK">INTERBANK (Liên ngân hàng - VND)</option>
                <option value="CORPORATE_OUTBOUND">CORPORATE_OUTBOUND (Doanh nghiệp)</option>
              </select>
            </label>
            <label className="form-field">
              <span>Chọn nhanh từ danh bạ</span>
              <select
                className="bank-input"
                defaultValue=""
                onChange={(e) => {
                  const selected = beneficiaries.find((item) => item.beneficiaryId === e.target.value);
                  if (!selected) return;
                  if (selected.beneficiaryType === "INTERBANK") {
                    setOperationType("INTERBANK");
                    setCurrency("VND");
                    setOperationReference(
                      selected.bankCode
                        ? `${selected.bankCode}-${selected.destinationReference}`
                        : selected.destinationReference,
                    );
                  } else {
                    setOperationReference(selected.destinationReference);
                  }
                }}
              >
                <option value="">— {beneficiaries.length > 0 ? "Chọn người thụ hưởng đã lưu" : "Chưa có thụ hưởng"} —</option>
                {beneficiaries.map((item) => (
                  <option key={item.beneficiaryId} value={item.beneficiaryId}>
                    {item.nickname} ({item.beneficiaryType === "INTERBANK" ? item.bankCode ?? "INTERBANK" : "INTERNAL"})
                  </option>
                ))}
              </select>
              <small className="muted"><Link href="/beneficiaries">Quản lý danh bạ thụ hưởng</Link></small>
            </label>
            <label className="form-field">
              <span>Tham chiếu đích / Ngân hàng nhận</span>
              <input
                className="bank-input"
                value={operationReference}
                onChange={(e) => setOperationReference(e.target.value)}
                maxLength={255}
                placeholder="vd: VCB-0123456789 (hoặc TIMEOUT để test sandbox)"
                required
              />
            </label>
            <label className="form-field">
              <span>Số tiền</span>
              <input
                className="bank-input"
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
                inputMode="decimal"
                placeholder="vd: 500000"
                required
              />
            </label>
            <label className="form-field">
              <span>Tiền tệ</span>
              <input
                className="bank-input"
                value={operationType === "INTERBANK" ? "VND" : currency}
                onChange={(e) => setCurrency(e.target.value.toUpperCase())}
                maxLength={3}
                disabled={operationType === "INTERBANK"}
                required
              />
            </label>
          </div>
          <div style={{ display: "flex", gap: "0.75rem", marginTop: "1rem", flexWrap: "wrap", alignItems: "center" }}>
            <button className="bank-button" type="submit" disabled={busy}>
              {busy ? "Đang xử lý..." : "Gửi yêu cầu"}
            </button>
            {feeQuote ? (
              <span className={feeQuote.withinPerTxnLimit ? "muted" : "field-error"}>
                Phí dự kiến: <strong>{new Intl.NumberFormat("vi-VN").format(feeQuote.feeAmount)} VND</strong> ·{" "}
                Hạn mức/lần: {new Intl.NumberFormat("vi-VN").format(feeQuote.maxPerTxnAmount)} VND
                {!feeQuote.withinPerTxnLimit ? " (VƯỢT HẠN MỨC)" : ""}
              </span>
            ) : null}
            {pendingKey ? (
              <span className="muted">
                Giữ nguyên khóa <code>{pendingKey.key}</code> khi thử lại để tránh tạo trùng.
              </span>
            ) : null}
          </div>
        </form>
      </section>

      <section className="panel" aria-labelledby="corp-lookup-heading">
        <div className="panel-header">
          <h2 id="corp-lookup-heading">Tra cứu theo Transfer ID</h2>
        </div>
        <form onSubmit={handleLookup} style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap" }}>
          <input
            className="bank-input"
            style={{ flex: "1 1 300px" }}
            value={lookupId}
            onChange={(e) => setLookupId(e.target.value)}
            placeholder="Nhập UUID transferId"
            required
          />
          <button className="bank-button secondary" type="submit" disabled={busy}>
            Tra cứu
          </button>
        </form>
      </section>

      <section className="panel" aria-labelledby="corp-list-heading">
        <div className="panel-header">
          <h2 id="corp-list-heading">Danh sách giao dịch theo Tổ chức</h2>
        </div>
        <form onSubmit={handleListByOrg} style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap", marginBottom: "1rem" }}>
          <input
            className="bank-input"
            style={{ flex: "1 1 260px" }}
            value={listOrgId}
            onChange={(e) => setListOrgId(e.target.value)}
            placeholder="Nhập Organization UUID"
            required
          />
          <select
            className="bank-input"
            value={listStatus}
            onChange={(e) => setListStatus(e.target.value)}
          >
            <option value="">Tất cả trạng thái</option>
            <option value="PENDING_APPROVAL">PENDING_APPROVAL</option>
            <option value="APPROVED">APPROVED</option>
            <option value="PENDING_INTERBANK">PENDING_INTERBANK</option>
            <option value="UNRESOLVED_INTERBANK">UNRESOLVED_INTERBANK</option>
            <option value="INTERBANK_SETTLED">INTERBANK_SETTLED</option>
            <option value="INTERBANK_FAILED">INTERBANK_FAILED</option>
            <option value="REJECTED">REJECTED</option>
          </select>
          <button className="bank-button secondary" type="submit" disabled={busy}>
            Tải danh sách
          </button>
        </form>
        {orgTransfers !== null ? (
          orgTransfers.length === 0 ? (
            <p className="muted" style={{ margin: 0 }}>Chưa có lệnh chuyển khoản nào cho tổ chức này.</p>
          ) : (
            <div className="data-table-scroll">
              <p className="muted" style={{ margin: "0 0 0.5rem" }}>Tổng: <strong>{orgTotal}</strong> lệnh</p>
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Transfer ID</th>
                    <th>Loại / Tham chiếu</th>
                    <th>Số tiền</th>
                    <th>Trạng thái</th>
                    <th>Cập nhật</th>
                    <th>Chọn</th>
                  </tr>
                </thead>
                <tbody>
                  {orgTransfers.map((item) => (
                    <tr key={item.transferId}>
                      <td><code>{item.transferId.slice(0, 8)}…</code></td>
                      <td>{item.operationType} · <code>{item.operationReference}</code></td>
                      <td><strong>{item.amount} {item.currency}</strong></td>
                      <td>
                        <StatusBadge tone={corporateTransferStatusTone(item.status)}>
                          {corporateTransferStatusLabel(item.status)}
                        </StatusBadge>
                      </td>
                      <td>{formatTimestamp(item.updatedAt)}</td>
                      <td>
                        <button
                          className="link-button"
                          type="button"
                          onClick={() => {
                            setTransfer(item);
                            setLookupId(item.transferId);
                          }}
                        >
                          Xem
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

      {error ? (
        <section className="panel" role="alert">
          <p className="field-error" style={{ margin: 0 }}>{error}</p>
        </section>
      ) : null}
      {notice ? (
        <section className="panel" role="status">
          <p style={{ margin: 0, fontWeight: 600 }}>{notice}</p>
        </section>
      ) : null}

      {transfer ? (
        <section className="panel" aria-labelledby="corp-detail-heading">
          <div className="panel-header" style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: "1rem", flexWrap: "wrap" }}>
            <div>
              <h2 id="corp-detail-heading">Trạng thái giao dịch</h2>
              <p className="muted">Transfer ID: <code>{transfer.transferId}</code></p>
            </div>
            <StatusBadge tone={corporateTransferStatusTone(transfer.status)}>
              {corporateTransferStatusLabel(transfer.status)}
            </StatusBadge>
          </div>

          {transfer.status === "UNRESOLVED_INTERBANK" ? (
            <div role="alert" style={{ padding: "0.85rem 1rem", marginBottom: "1rem", borderRadius: "0.5rem", background: "rgba(217, 119, 6, 0.12)" }}>
              <strong>Kết quả liên ngân hàng chưa xác định:</strong> Timeout hoặc nhà cung cấp chưa trả về kết quả cuối cùng.
              Tuyệt đối <strong>không tạo lệnh mới</strong> — hãy bấm <em>Làm mới thanh toán</em> hoặc chờ đối soát.
            </div>
          ) : null}

          <dl style={{ display: "grid", gap: "0.6rem", gridTemplateColumns: "minmax(160px, 220px) 1fr", margin: "0 0 1rem" }}>
            <dt className="muted">Organization ID</dt><dd><code>{transfer.organizationId}</code></dd>
            <dt className="muted">Loại / Tham chiếu</dt><dd>{transfer.operationType} — <code>{transfer.operationReference}</code></dd>
            <dt className="muted">Số tiền</dt><dd><strong>{transfer.amount} {transfer.currency}</strong></dd>
            <dt className="muted">Approval</dt><dd>{transfer.approvalStatus ?? "—"} (v{transfer.approvalPolicyVersion ?? "—"}) {transfer.approvalRequestId ? <code>{transfer.approvalRequestId}</code> : null}</dd>
            <dt className="muted">Payment</dt><dd>{transfer.paymentStatus ?? "—"} {transfer.paymentRequestId ? <code>{transfer.paymentRequestId}</code> : null}</dd>
            <dt className="muted">Correlation ID</dt><dd><code>{transfer.correlationId || "—"}</code></dd>
            <dt className="muted">Cập nhật lúc</dt><dd>{formatTimestamp(transfer.updatedAt)}</dd>
          </dl>

          <div style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap" }}>
            <button
              className="bank-button"
              type="button"
              disabled={busy || transfer.status !== "APPROVED"}
              onClick={() => void handleAction("execute")}
            >
              Thực thi giao dịch
            </button>
            <button
              className="bank-button secondary"
              type="button"
              disabled={busy}
              onClick={() => void handleAction("approval")}
            >
              Làm mới phê duyệt
            </button>
            <button
              className="bank-button secondary"
              type="button"
              disabled={busy || !transfer.paymentRequestId}
              onClick={() => void handleAction("payment")}
            >
              Làm mới thanh toán
            </button>
            <button
              className="bank-button secondary"
              type="button"
              disabled={busy || (transfer.status !== "PENDING_APPROVAL" && transfer.status !== "APPROVED")}
              onClick={() => void handleAction("cancel")}
            >
              Hủy giao dịch
            </button>
          </div>
        </section>
      ) : null}
    </div>
  );
}
