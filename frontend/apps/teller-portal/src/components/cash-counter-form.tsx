"use client";

import { useState, type FormEvent } from "react";
import {
  cashErrorMessage,
  cashStatusLabel,
  cashStatusTone,
  parseCashTransaction,
  requestCashBff,
  validateCreateCashInput,
  type CashTransactionRecord,
  type CashTransactionType,
} from "@corebank/api-contracts/teller-cash";
import { StatusBadge } from "@corebank/ui/status-badge";

function makeIdempotencyKey(type: CashTransactionType) {
  const prefix = type === "DEPOSIT" ? "dep" : "wd";
  return typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
    ? `${prefix}-${crypto.randomUUID()}`
    : `${prefix}-${Date.now()}`;
}

export function CashCounterForm({ type }: { type: CashTransactionType }) {
  const [accountId, setAccountId] = useState("");
  const [amount, setAmount] = useState("");
  const [referenceNote, setReferenceNote] = useState("");
  const [pendingKey, setPendingKey] = useState<{ fingerprint: string; key: string } | null>(null);
  const [resultTx, setResultTx] = useState<CashTransactionRecord | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const isWithdrawal = type === "WITHDRAWAL";
  const endpoint = isWithdrawal ? "/api/cash/withdrawals" : "/api/cash/deposits";

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    const validated = validateCreateCashInput({
      accountId: accountId.trim(),
      amount: amount.trim(),
      currency: "VND",
      ...(referenceNote.trim() ? { referenceNote: referenceNote.trim() } : {}),
    });
    if (!validated) {
      setError("Vui lòng nhập UUID tài khoản hợp lệ và số tiền VND dương.");
      return;
    }
    const fingerprint = JSON.stringify({ type, ...validated });
    const idempotencyKey =
      pendingKey?.fingerprint === fingerprint ? pendingKey.key : makeIdempotencyKey(type);
    setPendingKey({ fingerprint, key: idempotencyKey });
    setBusy(true);
    const res = await requestCashBff(endpoint, { method: "POST", body: validated, idempotencyKey });
    setBusy(false);
    if (!res.ok) {
      if (res.status !== 503) setPendingKey(null);
      setError(cashErrorMessage(res.problem?.code, res.error, res.problem?.detail));
      return;
    }
    const parsed = parseCashTransaction(res.payload);
    if (!parsed) {
      setError(cashErrorMessage(undefined, "invalid_response"));
      return;
    }
    setPendingKey(null);
    setResultTx(parsed);
  }

  async function handleReconcile() {
    if (!resultTx) return;
    setBusy(true);
    setError(null);
    const res = await requestCashBff(`/api/cash/transactions/${resultTx.transactionId}/reconcile`, {
      method: "POST",
    });
    setBusy(false);
    if (!res.ok) {
      setError(cashErrorMessage(res.problem?.code, res.error, res.problem?.detail));
      return;
    }
    const parsed = parseCashTransaction(res.payload);
    if (parsed) setResultTx(parsed);
  }

  return (
    <div style={{ display: "grid", gap: "1.25rem" }}>
      <section className="panel">
        <form onSubmit={handleSubmit} className="bank-form">
          <div style={{ display: "grid", gap: "0.9rem", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))" }}>
            <label className="form-field">
              <span>Account ID (UUID)</span>
              <input className="bank-input" value={accountId} onChange={(e) => setAccountId(e.target.value)} required placeholder="UUID tài khoản khách hàng" />
            </label>
            <label className="form-field">
              <span>Số tiền (VND)</span>
              <input className="bank-input" value={amount} onChange={(e) => setAmount(e.target.value)} inputMode="decimal" required placeholder="vd: 1000000" />
            </label>
            <label className="form-field">
              <span>Nội dung / tham chiếu</span>
              <input className="bank-input" value={referenceNote} onChange={(e) => setReferenceNote(e.target.value)} maxLength={255} placeholder="Tùy chọn" />
            </label>
          </div>
          {isWithdrawal ? (
            <p className="muted" style={{ marginTop: "0.75rem" }}>
              Giao dịch rút ≥ <strong>50.000.000 VND</strong> sẽ chuyển trạng thái <code>PENDING_APPROVAL</code> để Branch Manager duyệt theo Maker–Checker.
            </p>
          ) : null}
          <div style={{ display: "flex", gap: "0.75rem", marginTop: "1rem", alignItems: "center", flexWrap: "wrap" }}>
            <button className="bank-button" type="submit" disabled={busy}>
              {busy ? "Đang xử lý..." : isWithdrawal ? "Lập lệnh rút tiền" : "Thực hiện nộp tiền"}
            </button>
            {pendingKey ? <span className="muted">Giữ khóa <code>{pendingKey.key}</code> khi thử lại.</span> : null}
          </div>
        </form>
      </section>

      {error ? <section className="panel" role="alert"><p className="field-error" style={{ margin: 0 }}>{error}</p></section> : null}

      {resultTx ? (
        <section className="panel" aria-live="polite">
          <div className="panel-header" style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
            <h2>Kết quả giao dịch</h2>
            <StatusBadge tone={cashStatusTone(resultTx.status)}>{cashStatusLabel(resultTx.status)}</StatusBadge>
          </div>
          {resultTx.status === "UNKNOWN" ? (
            <div role="alert" style={{ padding: "0.75rem", marginBottom: "0.75rem", borderRadius: "0.5rem", background: "rgba(217,119,6,0.12)" }}>
              Kết quả từ Ledger chưa xác định — tuyệt đối <strong>không tạo lệnh mới</strong>. Bấm <em>Đối soát Ledger</em>.
            </div>
          ) : null}
          <dl style={{ display: "grid", gap: "0.5rem", gridTemplateColumns: "minmax(160px, 210px) 1fr", margin: 0 }}>
            <dt className="muted">Transaction ID</dt><dd><code>{resultTx.transactionId}</code></dd>
            <dt className="muted">Tài khoản</dt><dd><code>{resultTx.maskedAccountNumber}</code></dd>
            <dt className="muted">Số tiền</dt><dd><strong>{resultTx.amount} {resultTx.currency}</strong></dd>
            <dt className="muted">Ledger Journal</dt><dd>{resultTx.ledgerJournalId ? <code>{resultTx.ledgerJournalId}</code> : "—"}</dd>
            <dt className="muted">Biên nhận</dt><dd>{resultTx.receiptId ? <a href={`/receipts?receiptId=${resultTx.receiptId}`}><code>{resultTx.receiptId}</code></a> : "Chưa phát hành"}</dd>
          </dl>
          {resultTx.status === "UNKNOWN" || resultTx.status === "PROCESSING" ? (
            <div style={{ marginTop: "1rem" }}>
              <button className="bank-button secondary" type="button" disabled={busy} onClick={() => void handleReconcile()}>
                Đối soát Ledger
              </button>
            </div>
          ) : null}
        </section>
      ) : null}
    </div>
  );
}
