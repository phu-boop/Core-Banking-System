"use client";

import { useEffect, useState } from "react";
import {
  cashErrorMessage,
  cashStatusLabel,
  cashStatusTone,
  parseCashPage,
  parseCashTransaction,
  requestCashBff,
  type CashPage,
} from "@corebank/api-contracts/teller-cash";
import { StatusBadge } from "@corebank/ui/status-badge";

export function CashApprovalsWorkspace() {
  const [data, setData] = useState<CashPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [reasons, setReasons] = useState<Record<string, string>>({});
  const [detailTx, setDetailTx] = useState<Record<string, unknown> | null>(null);
  const [tick, setTick] = useState(0);

  useEffect(() => {
    let cancelled = false;
    requestCashBff("/api/cash/transactions?status=PENDING_APPROVAL").then((res) => {
      if (cancelled) return;
      setLoading(false);
      if (!res.ok) {
        setData(null);
        setError(cashErrorMessage(res.problem?.code, res.error, res.problem?.detail));
        return;
      }
      const parsed = parseCashPage(res.payload);
      if (!parsed) {
        setData(null);
        setError(cashErrorMessage(undefined, "invalid_response"));
        return;
      }
      setError(null);
      setData(parsed);
    });
    return () => { cancelled = true; };
  }, [tick]);

  async function viewDetail(transactionId: string) {
    if (detailTx && detailTx.transactionId === transactionId) {
      setDetailTx(null);
      return;
    }
    const res = await requestCashBff(`/api/cash/transactions/${transactionId}`);
    if (!res.ok) {
      setError(cashErrorMessage(res.problem?.code, res.error, res.problem?.detail));
      return;
    }
    setDetailTx(res.payload as Record<string, unknown>);
  }

  async function reconcile(transactionId: string) {
    setError(null);
    setNotice(null);
    const res = await requestCashBff(`/api/cash/transactions/${transactionId}/reconcile`, { method: "POST" });
    if (!res.ok) {
      setError(cashErrorMessage(res.problem?.code, res.error, res.problem?.detail));
      return;
    }
    const updated = parseCashTransaction(res.payload);
    setNotice(updated ? `Đã đối soát ${updated.transactionId}: ${cashStatusLabel(updated.status)}.` : "Đã đối soát.");
    setTick((t) => t + 1);
  }

  async function decide(transactionId: string, decision: "APPROVE" | "REJECT") {
    setError(null);
    setNotice(null);
    const reason = (reasons[transactionId] ?? "").trim();
    if (decision === "REJECT" && !reason) {
      setError("Vui lòng nhập lý do khi từ chối.");
      return;
    }
    const res = await requestCashBff(`/api/cash/transactions/${transactionId}/decisions`, {
      method: "POST",
      body: { decision, ...(reason ? { reason } : {}) },
    });
    if (!res.ok) {
      setError(cashErrorMessage(res.problem?.code, res.error, res.problem?.detail));
      return;
    }
    const updated = parseCashTransaction(res.payload);
    setNotice(updated ? `Đã xử lý ${updated.transactionId}: ${cashStatusLabel(updated.status)}.` : "Đã cập nhật.");
    setTick((t) => t + 1);
  }

  return (
    <section className="panel">
      <div className="panel-header" style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
        <div>
          <h2>Rút tiền mặt vượt ngưỡng chờ duyệt</h2>
          <p className="muted">Chỉ Branch Manager khác người lập lệnh mới được duyệt (<code>cash:approve</code>).</p>
        </div>
        <button className="bank-button secondary" type="button" onClick={() => setTick((t) => t + 1)}>
          Tải lại
        </button>
      </div>
      {error ? <p className="field-error" role="alert">{error}</p> : null}
      {notice ? <p role="status" style={{ fontWeight: 600 }}>{notice}</p> : null}
      {loading ? <p className="muted">Đang tải...</p> : !data || data.items.length === 0 ? (
        <p className="muted">Không có yêu cầu rút tiền mặt nào đang chờ duyệt.</p>
      ) : (
        <div style={{ overflowX: "auto" }}>
          <table className="bank-table" style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead>
              <tr><th>Tài khoản</th><th>Số tiền</th><th>Trạng thái</th><th>Lý do (khi từ chối)</th><th>Quyết định</th></tr>
            </thead>
            <tbody>
              {data.items.map((tx) => (
                <tr key={tx.transactionId}>
                  <td><code>{tx.maskedAccountNumber}</code></td>
                  <td><strong>{tx.amount} {tx.currency}</strong></td>
                  <td><StatusBadge tone={cashStatusTone(tx.status)}>{cashStatusLabel(tx.status)}</StatusBadge></td>
                  <td>
                    <input
                      className="bank-input"
                      value={reasons[tx.transactionId] ?? ""}
                      onChange={(e) => setReasons((prev) => ({ ...prev, [tx.transactionId]: e.target.value }))}
                      placeholder="Nhập lý do..."
                    />
                  </td>
                  <td style={{ display: "flex", gap: "0.5rem", flexWrap: "wrap" }}>
                    <button className="bank-button" type="button" onClick={() => void decide(tx.transactionId, "APPROVE")}>Duyệt</button>
                    <button className="bank-button secondary" type="button" onClick={() => void decide(tx.transactionId, "REJECT")}>Từ chối</button>
                    <button className="bank-button secondary" type="button" onClick={() => void viewDetail(tx.transactionId)}>Chi tiết</button>
                    {(tx.status === "UNKNOWN" || tx.status === "PROCESSING") ? (
                      <button className="bank-button secondary" type="button" onClick={() => void reconcile(tx.transactionId)}>Đối soát</button>
                    ) : null}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {detailTx ? (
        <div className="state-box" style={{ marginTop: 16 }}>
          <strong>Chi tiết giao dịch — <code>{String(detailTx.transactionId ?? "")}</code></strong>
          <dl className="review-grid" style={{ marginTop: 8 }}>
            <div><dt>Loại / Trạng thái</dt><dd>{String(detailTx.type ?? "—")} · {String(detailTx.status ?? "—")}</dd></div>
            <div><dt>Số tiền</dt><dd>{String(detailTx.amount ?? "—")} {String(detailTx.currency ?? "VND")}</dd></div>
            <div><dt>Receipt ID</dt><dd><code>{String(detailTx.receiptId ?? "—")}</code></dd></div>
            <div><dt>Ledger Journal ID</dt><dd><code>{String(detailTx.ledgerJournalId ?? "—")}</code></dd></div>
            <div><dt>Correlation ID</dt><dd><code>{String(detailTx.correlationId ?? "—")}</code></dd></div>
          </dl>
        </div>
      ) : null}
    </section>
  );
}
