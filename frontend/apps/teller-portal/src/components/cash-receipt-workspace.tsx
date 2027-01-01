"use client";

import { useState, type FormEvent } from "react";
import {
  cashErrorMessage,
  isCashUuid,
  parseCashReceipt,
  requestCashBff,
  type CashReceiptRecord,
} from "@corebank/api-contracts/teller-cash";
import { StatusBadge } from "@corebank/ui/status-badge";

export function CashReceiptWorkspace({ initialReceiptId = "" }: { initialReceiptId?: string }) {
  const [receiptId, setReceiptId] = useState(initialReceiptId);
  const [reason, setReason] = useState("");
  const [receipt, setReceipt] = useState<CashReceiptRecord | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function handleLookup(event: FormEvent) {
    event.preventDefault();
    setError(null);
    const trimmed = receiptId.trim();
    if (!isCashUuid(trimmed)) {
      setError("Receipt ID phải là UUID hợp lệ.");
      return;
    }
    setBusy(true);
    const res = await requestCashBff(`/api/cash/receipts/${trimmed}`);
    setBusy(false);
    if (!res.ok) {
      setReceipt(null);
      setError(cashErrorMessage(res.problem?.code, res.error, res.problem?.detail));
      return;
    }
    const parsed = parseCashReceipt(res.payload);
    if (!parsed) {
      setError(cashErrorMessage(undefined, "invalid_response"));
      return;
    }
    setReceipt(parsed);
  }

  async function handleReprint() {
    if (!receipt) return;
    setBusy(true);
    setError(null);
    const res = await requestCashBff(`/api/cash/receipts/${receipt.receiptId}/reprint`, {
      method: "POST",
      body: reason.trim() ? { reason: reason.trim() } : {},
    });
    setBusy(false);
    if (!res.ok) {
      setError(cashErrorMessage(res.problem?.code, res.error, res.problem?.detail));
      return;
    }
    const parsed = parseCashReceipt(res.payload);
    if (parsed) {
      setReceipt(parsed);
      setReason("");
    }
  }

  return (
    <div style={{ display: "grid", gap: "1.25rem" }}>
      <section className="panel">
        <form onSubmit={handleLookup} style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap" }}>
          <input
            className="bank-input"
            style={{ flex: "1 1 300px" }}
            value={receiptId}
            onChange={(e) => setReceiptId(e.target.value)}
            placeholder="Nhập UUID receiptId"
            required
          />
          <button className="bank-button" type="submit" disabled={busy}>Tra cứu biên nhận</button>
        </form>
      </section>
      {error ? <section className="panel" role="alert"><p className="field-error" style={{ margin: 0 }}>{error}</p></section> : null}
      {receipt ? (
        <section className="panel">
          <div className="panel-header" style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
            <div>
              <h2>{receipt.receiptNumber}</h2>
              <p className="muted">Số lần in lại: {receipt.reprintCount}</p>
            </div>
            <StatusBadge tone={receipt.copy ? "warning" : "success"}>
              {receipt.copy ? "BẢN SAO (COPY)" : "BẢN GỐC"}
            </StatusBadge>
          </div>
          <pre style={{ overflowX: "auto", padding: "0.75rem", background: "rgba(0,0,0,0.03)", borderRadius: "0.5rem" }}>
            {receipt.snapshotJson}
          </pre>
          <div style={{ display: "flex", gap: "0.75rem", marginTop: "1rem", flexWrap: "wrap" }}>
            <input
              className="bank-input"
              style={{ flex: "1 1 240px" }}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="Lý do in lại (được ghi audit)"
            />
            <button className="bank-button secondary" type="button" disabled={busy} onClick={() => void handleReprint()}>
              Ghi nhận in lại (COPY)
            </button>
            <button className="bank-button secondary" type="button" onClick={() => window.print()}>
              In trình duyệt
            </button>
          </div>
        </section>
      ) : null}
    </div>
  );
}
