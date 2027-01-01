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

export function CashHistoryWorkspace() {
  const [data, setData] = useState<CashPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [refreshTick, setRefreshTick] = useState(0);

  useEffect(() => {
    let cancelled = false;
    requestCashBff("/api/cash/transactions?page=0&size=50").then((res) => {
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
  }, [refreshTick]);

  async function handleReconcile(transactionId: string) {
    setError(null);
    const res = await requestCashBff(`/api/cash/transactions/${transactionId}/reconcile`, { method: "POST" });
    if (!res.ok) {
      setError(cashErrorMessage(res.problem?.code, res.error, res.problem?.detail));
      return;
    }
    parseCashTransaction(res.payload);
    setRefreshTick((t) => t + 1);
  }

  return (
    <section className="panel">
      <div className="panel-header" style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
        <div>
          <h2>Lịch sử giao dịch tiền mặt tại chi nhánh</h2>
          <p className="muted">Không gọi trực tiếp Ledger; chỉ hiển thị số tài khoản đã mask.</p>
        </div>
        <button className="bank-button secondary" type="button" onClick={() => setRefreshTick((t) => t + 1)}>
          Tải lại
        </button>
      </div>
      {error ? <p className="field-error" role="alert">{error}</p> : null}
      {loading ? <p className="muted">Đang tải...</p> : !data || data.items.length === 0 ? (
        <p className="muted">Chưa có giao dịch tiền mặt nào trong chi nhánh.</p>
      ) : (
        <div style={{ overflowX: "auto" }}>
          <table className="bank-table" style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead>
              <tr><th>Loại</th><th>Tài khoản</th><th>Số tiền</th><th>Trạng thái</th><th>Biên nhận</th><th>Thao tác</th></tr>
            </thead>
            <tbody>
              {data.items.map((tx) => (
                <tr key={tx.transactionId}>
                  <td>{tx.type}</td>
                  <td><code>{tx.maskedAccountNumber}</code></td>
                  <td>{tx.amount} {tx.currency}</td>
                  <td><StatusBadge tone={cashStatusTone(tx.status)}>{cashStatusLabel(tx.status)}</StatusBadge></td>
                  <td>{tx.receiptId ? <a href={`/receipts?receiptId=${tx.receiptId}`}>Xem</a> : "—"}</td>
                  <td>
                    {(tx.status === "UNKNOWN" || tx.status === "PROCESSING") ? (
                      <button className="bank-button secondary" type="button" onClick={() => void handleReconcile(tx.transactionId)}>
                        Đối soát
                      </button>
                    ) : "—"}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
