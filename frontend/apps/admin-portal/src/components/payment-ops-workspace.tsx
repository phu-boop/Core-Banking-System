"use client";

import { useState } from "react";
import type { FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  isPaymentUuid,
  parsePaymentRecord,
  PAYMENT_OUTCOMES,
  paymentOpsErrorMessage,
  paymentStatusLabel,
  paymentStatusTone,
  validatePaymentOutcomeInput,
} from "@corebank/api-contracts/payment-ops";
import type { PaymentOutcome, PaymentRecord } from "@corebank/api-contracts/payment-ops";

function formatDate(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

export function PaymentOpsWorkspace() {
  const [lookupId, setLookupId] = useState("");
  const [payment, setPayment] = useState<PaymentRecord | null>(null);
  const [outcome, setOutcome] = useState<PaymentOutcome>("SETTLED");
  const [outcomeSource, setOutcomeSource] = useState("");
  const [providerReference, setProviderReference] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  async function readError(response: Response): Promise<string> {
    let payload: unknown = null;
    try {
      payload = (await response.json()) as unknown;
    } catch {
      payload = null;
    }
    const err = typeof payload === "object" && payload !== null && "error" in payload
      ? String((payload as { error?: unknown }).error ?? "")
      : undefined;
    const detail = typeof payload === "object" && payload !== null && "detail" in payload
      && typeof (payload as { detail?: unknown }).detail === "string"
      ? (payload as { detail: string }).detail
      : undefined;
    return paymentOpsErrorMessage(response.status, err, detail);
  }

  async function handleLookup(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setNotice(null);
    const trimmed = lookupId.trim();
    if (!isPaymentUuid(trimmed)) {
      setError("Payment ID phải là UUID hợp lệ.");
      return;
    }
    setBusy(true);
    try {
      const response = await fetch(`/api/payments/${trimmed}`, {
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setError(await readError(response));
        return;
      }
      const parsed = parsePaymentRecord((await response.json()) as unknown);
      if (!parsed) {
        setError(paymentOpsErrorMessage(502, "invalid_response"));
        return;
      }
      setPayment(parsed);
    } catch {
      setError(paymentOpsErrorMessage(503, "unavailable"));
    } finally {
      setBusy(false);
    }
  }

  async function handleReconcile() {
    if (!payment || busy) return;
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const response = await fetch(`/api/payments/${payment.paymentId}/reconcile`, {
        method: "POST",
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setError(await readError(response));
        return;
      }
      const parsed = parsePaymentRecord((await response.json()) as unknown);
      if (!parsed) {
        setError(paymentOpsErrorMessage(502, "invalid_response"));
        return;
      }
      setPayment(parsed);
      setNotice(`Đã đối soát lại payment ${parsed.paymentId} (trạng thái: ${paymentStatusLabel(parsed.status)}).`);
    } catch {
      setError(paymentOpsErrorMessage(503, "unavailable"));
    } finally {
      setBusy(false);
    }
  }

  async function handleRecordOutcome(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!payment || busy) return;
    setError(null);
    setNotice(null);

    const validated = validatePaymentOutcomeInput({
      outcome,
      outcomeSource,
      providerReference,
    });
    if (!validated) {
      setError("Vui lòng chọn kết quả và nhập nguồn xác minh (outcomeSource) hợp lệ.");
      return;
    }

    setBusy(true);
    try {
      const response = await fetch(`/api/payments/${payment.paymentId}/outcomes`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify(validated),
      });
      if (!response.ok) {
        setError(await readError(response));
        return;
      }
      const parsed = parsePaymentRecord((await response.json()) as unknown);
      if (!parsed) {
        setError(paymentOpsErrorMessage(502, "invalid_response"));
        return;
      }
      setPayment(parsed);
      setOutcomeSource("");
      setProviderReference("");
      setNotice(`Đã ghi nhận kết quả xác minh ${parsed.status} cho payment ${parsed.paymentId}.`);
    } catch {
      setError(paymentOpsErrorMessage(503, "unavailable"));
    } finally {
      setBusy(false);
    }
  }

  const isTerminal = payment?.status === "SETTLED" || payment?.status === "FAILED";

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="payment-lookup-title">
        <div className="panel-heading">
          <h2 id="payment-lookup-title">Tra cứu Payment liên ngân hàng</h2>
          <StatusBadge tone="warning">PRIVILEGED OPS</StatusBadge>
        </div>
        <p className="panel-note">
          Dành cho Ops có quyền <code>payment:read</code> / <code>payment:reconcile</code>. Riêng thao tác ghi nhận kết
          quả xác minh thủ công yêu cầu quyền tách biệt <code>payment:outcome:record</code>.
        </p>
        <form className="bank-form" onSubmit={handleLookup} noValidate>
          <div style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap" }}>
            <input
              aria-label="Payment ID"
              className="bank-input"
              style={{ flex: "1 1 320px" }}
              placeholder="Nhập UUID paymentId"
              value={lookupId}
              onChange={(event) => setLookupId(event.target.value)}
              required
            />
            <button className="bank-button" disabled={busy} type="submit">
              {busy ? "Đang tải…" : "Tra cứu"}
            </button>
          </div>
        </form>
      </section>

      {error ? (
        <section className="bank-panel" role="alert">
          <div className="state-box">
            <p className="field-error" style={{ margin: 0 }}>{error}</p>
          </div>
        </section>
      ) : null}

      {notice ? (
        <section className="bank-panel" role="status">
          <div className="state-box">
            <strong>{notice}</strong>
          </div>
        </section>
      ) : null}

      {payment ? (
        <>
          <section className="bank-panel" aria-labelledby="payment-detail-title">
            <div className="panel-heading">
              <div>
                <h2 id="payment-detail-title">Chi tiết payment</h2>
                <p className="muted-note">Payment ID: <code>{payment.paymentId}</code></p>
              </div>
              <StatusBadge tone={paymentStatusTone(payment.status)}>
                {paymentStatusLabel(payment.status)}
              </StatusBadge>
            </div>

            {payment.status === "UNRESOLVED" ? (
              <div className="state-box" role="alert" style={{ marginBottom: 16 }}>
                <strong>Cảnh báo:</strong> Kết quả từ provider đang chưa xác định (<code>UNRESOLVED</code>).
                Hệ thống khóa chuyển sang <code>FAILED</code> cho đến khi có đối soát hoặc bằng chứng xác minh chính thức.
              </div>
            ) : null}

            <div className="form-grid" style={{ padding: "0 22px 18px" }}>
              <div>
                <p className="muted-note">Transfer ID</p>
                <code>{payment.transferId}</code>
              </div>
              <div>
                <p className="muted-note">Số tiền</p>
                <strong>{payment.amount} {payment.currency}</strong>
              </div>
              <div>
                <p className="muted-note">Đích tham chiếu</p>
                <code>{payment.destinationReference}</code>
              </div>
              <div>
                <p className="muted-note">Provider reference</p>
                <code>{payment.providerReference ?? "—"}</code>
              </div>
              <div>
                <p className="muted-note">Correlation ID</p>
                <code>{payment.correlationId || "—"}</code>
              </div>
              <div>
                <p className="muted-note">Cập nhật lúc</p>
                <span>{formatDate(payment.updatedAt)}</span>
              </div>
            </div>

            <div className="form-actions" style={{ padding: "0 22px 20px" }}>
              <button
                className="bank-button secondary"
                disabled={busy || isTerminal}
                onClick={() => void handleReconcile()}
                type="button"
              >
                Đối soát lại (Reconcile)
              </button>
            </div>
          </section>

          <section className="bank-panel" aria-labelledby="payment-outcome-title">
            <div className="panel-heading">
              <h2 id="payment-outcome-title">Ghi nhận kết quả xác minh thủ công</h2>
              <StatusBadge tone={isTerminal ? "neutral" : "danger"}>
                {isTerminal ? "TERMINAL LOCKED" : "payment:outcome:record"}
              </StatusBadge>
            </div>
            <p className="panel-note">
              Chỉ sử dụng khi đã có bằng chứng từ báo cáo đối soát ngân hàng / provider. Bản ghi đã đạt{" "}
              <code>SETTLED</code> hoặc <code>FAILED</code> bị khóa bất biến và sẽ trả <code>409</code> nếu gửi kết quả khác.
            </p>
            <form className="bank-form" onSubmit={handleRecordOutcome} noValidate>
              <div className="form-grid">
                <label>
                  Kết quả xác minh
                  <select
                    disabled={busy || isTerminal}
                    value={outcome}
                    onChange={(event) => setOutcome(event.target.value as PaymentOutcome)}
                  >
                    {PAYMENT_OUTCOMES.map((item) => (
                      <option key={item} value={item}>
                        {paymentStatusLabel(item)} ({item})
                      </option>
                    ))}
                  </select>
                </label>
                <label>
                  Nguồn xác minh (outcomeSource) <span aria-hidden="true">*</span>
                  <input
                    disabled={busy || isTerminal}
                    maxLength={120}
                    placeholder="vd: NAPAS_RECON_20270102"
                    value={outcomeSource}
                    onChange={(event) => setOutcomeSource(event.target.value)}
                    required
                  />
                </label>
                <label className="full-row">
                  Provider reference (tùy chọn)
                  <input
                    disabled={busy || isTerminal}
                    maxLength={255}
                    placeholder="Mã giao dịch tham chiếu từ provider nếu có"
                    value={providerReference}
                    onChange={(event) => setProviderReference(event.target.value)}
                  />
                </label>
              </div>
              <div className="form-actions">
                <button className="bank-button" disabled={busy || isTerminal} type="submit">
                  {busy ? "Đang ghi nhận…" : "Ghi nhận kết quả"}
                </button>
              </div>
            </form>
          </section>
        </>
      ) : null}
    </div>
  );
}
