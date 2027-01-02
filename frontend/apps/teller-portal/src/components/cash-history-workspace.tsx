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

type CashAuditEntry = {
  auditId: string;
  action: string;
  result: string;
  detail: string | null;
  actorUserId: string | null;
  correlationId: string | null;
  createdAt: string;
};

export function CashHistoryWorkspace() {
  const [data, setData] = useState<CashPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [refreshTick, setRefreshTick] = useState(0);
  const [auditTxId, setAuditTxId] = useState<string | null>(null);
  const [auditItems, setAuditItems] = useState<CashAuditEntry[]>([]);
  const [auditLoading, setAuditLoading] = useState(false);
  const [detailTx, setDetailTx] = useState<Record<string, unknown> | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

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

  async function handleViewDetail(transactionId: string) {
    if (detailTx && detailTx.transactionId === transactionId) {
      setDetailTx(null);
      return;
    }
    setDetailLoading(true);
    try {
      const response = await fetch(`/api/cash/transactions/${transactionId}`, {
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setDetailTx(null);
        setError("Không thể tải chi tiết giao dịch tiền mặt.");
        return;
      }
      setDetailTx((await response.json()) as Record<string, unknown>);
    } finally {
      setDetailLoading(false);
    }
  }

  async function handleViewAudit(transactionId: string) {
    if (auditTxId === transactionId) {
      setAuditTxId(null);
      setAuditItems([]);
      return;
    }
    setAuditTxId(transactionId);
    setAuditLoading(true);
    try {
      const response = await fetch(`/api/cash/transactions/${transactionId}/audit`, {
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setAuditItems([]);
        setError("Không thể tải lịch sử audit cho giao dịch này.");
        return;
      }
      const payload = (await response.json()) as { items?: CashAuditEntry[] };
      setAuditItems(Array.isArray(payload.items) ? payload.items : []);
    } finally {
      setAuditLoading(false);
    }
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
                    <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                      {(tx.status === "UNKNOWN" || tx.status === "PROCESSING") ? (
                        <button className="bank-button secondary" type="button" onClick={() => void handleReconcile(tx.transactionId)}>
                          Đối soát
                        </button>
                      ) : null}
                      <button className="bank-button secondary" type="button" onClick={() => void handleViewDetail(tx.transactionId)}>
                        {detailTx?.transactionId === tx.transactionId ? "Ẩn chi tiết" : "Chi tiết"}
                      </button>
                      <button className="bank-button secondary" type="button" onClick={() => void handleViewAudit(tx.transactionId)}>
                        {auditTxId === tx.transactionId ? "Ẩn audit" : "Audit"}
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {detailLoading ? <p className="muted">Đang tải chi tiết…</p> : null}
      {detailTx ? (
        <div className="state-box" style={{ marginTop: 16 }}>
          <strong>Chi tiết giao dịch — <code>{String(detailTx.transactionId ?? "")}</code></strong>
          <dl className="review-grid" style={{ marginTop: 8 }}>
            <div><dt>Loại / Trạng thái</dt><dd>{String(detailTx.type ?? "—")} · {String(detailTx.status ?? "—")}</dd></div>
            <div><dt>Số tiền</dt><dd>{String(detailTx.amount ?? "—")} {String(detailTx.currency ?? "VND")}</dd></div>
            <div><dt>Receipt ID</dt><dd><code>{String(detailTx.receiptId ?? "—")}</code></dd></div>
            <div><dt>Ledger Journal ID</dt><dd><code>{String(detailTx.ledgerJournalId ?? "—")}</code></dd></div>
            <div><dt>Correlation ID</dt><dd><code>{String(detailTx.correlationId ?? "—")}</code></dd></div>
            <div><dt>Cập nhật</dt><dd>{detailTx.updatedAt ? new Date(String(detailTx.updatedAt)).toLocaleString("vi-VN") : "—"}</dd></div>
          </dl>
        </div>
      ) : null}
      {auditTxId ? (
        <div className="state-box" style={{ marginTop: 16 }}>
          <strong>Audit trail — <code>{auditTxId}</code></strong>
          {auditLoading ? (
            <p className="muted">Đang tải lịch sử audit…</p>
          ) : auditItems.length === 0 ? (
            <p className="muted">Chưa có bản ghi audit.</p>
          ) : (
            <table className="bank-table" style={{ width: "100%", borderCollapse: "collapse", marginTop: 8 }}>
              <thead>
                <tr><th>Hành động</th><th>Kết quả</th><th>Chi tiết</th><th>Thời điểm</th></tr>
              </thead>
              <tbody>
                {auditItems.map((entry) => (
                  <tr key={entry.auditId}>
                    <td><strong>{entry.action}</strong></td>
                    <td>{entry.result}</td>
                    <td>{entry.detail ?? "—"}</td>
                    <td>{new Date(entry.createdAt).toLocaleString("vi-VN")}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      ) : null}
    </section>
  );
}
