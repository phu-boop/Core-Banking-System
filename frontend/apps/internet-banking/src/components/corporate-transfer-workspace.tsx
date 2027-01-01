"use client";

import { useState, type FormEvent } from "react";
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
  const [pendingKey, setPendingKey] = useState<{ fingerprint: string; key: string } | null>(null);

  const [lookupId, setLookupId] = useState("");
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

    setBusy(true);
    const result = await requestCorporateTransferBff("/api/transfers/corporate", {
      method: "POST",
      body: validated,
      idempotencyKey,
    });
    setBusy(false);

    if (!result.ok) {
      if (result.status !== 503) setPendingKey(null);
      setError(corporateTransferErrorMessage(result.problem?.code, result.error, result.problem?.detail));
      return;
    }

    const parsed = parseCorporateTransfer(result.payload);
    if (!parsed) {
      setError(corporateTransferErrorMessage(undefined, "invalid_response"));
      return;
    }
    setPendingKey(null);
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

  async function handleRefresh(kind: "approval" | "payment") {
    if (!transfer) return;
    setError(null);
    setNotice(null);
    setBusy(true);
    const result = await requestCorporateTransferBff(
      `/api/transfers/corporate/${transfer.transferId}/${kind}/refresh`,
      { method: "POST" },
    );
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
        : "Đã làm mới trạng thái thanh toán liên ngân hàng.",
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
              <input
                className="bank-input"
                value={organizationId}
                onChange={(e) => setOrganizationId(e.target.value)}
                placeholder="UUID tổ chức"
                required
              />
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
              className="bank-button secondary"
              type="button"
              disabled={busy}
              onClick={() => void handleRefresh("approval")}
            >
              Làm mới phê duyệt
            </button>
            <button
              className="bank-button secondary"
              type="button"
              disabled={busy || !transfer.paymentRequestId}
              onClick={() => void handleRefresh("payment")}
            >
              Làm mới thanh toán
            </button>
          </div>
        </section>
      ) : null}
    </div>
  );
}
