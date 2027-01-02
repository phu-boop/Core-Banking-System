"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { formatVnd, parseAccounts, parsePostedBalance } from "@corebank/api-contracts";
import type { AccountSummary } from "@corebank/api-contracts";
import {
  parseRetailHistoryPage,
  retailHistoryStatusLabel,
  retailHistoryStatusTone,
} from "@corebank/api-contracts/retail-history";
import type { RetailHistoryItem } from "@corebank/api-contracts/retail-history";
import { StatusBadge } from "@corebank/ui/status-badge";

export function AccountDetailPanel({ accountId }: { accountId: string }) {
  const [account, setAccount] = useState<AccountSummary | null>(null);
  const [balance, setBalance] = useState<{ postedBalance: string; currency: string; asOf: string } | null>(null);
  const [history, setHistory] = useState<RetailHistoryItem[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    void Promise.all([
      fetch("/api/accounts", { credentials: "same-origin", cache: "no-store" }),
      fetch(`/api/accounts/${accountId}/balance`, { credentials: "same-origin", cache: "no-store" }),
      fetch(`/api/transfers/internal?accountId=${accountId}&page=0&size=10`, { credentials: "same-origin", cache: "no-store" }),
    ])
      .then(async ([accRes, balRes, histRes]) => {
        if (!active) return;
        if (!accRes.ok) {
          setError("Không thể tải thông tin tài khoản.");
          setLoading(false);
          return;
        }
        const accounts = parseAccounts((await accRes.json()) as unknown) ?? [];
        const matched = accounts.find((item) => item.accountId === accountId) ?? null;
        if (!matched) {
          setError("Không tìm thấy tài khoản thuộc hồ sơ của bạn.");
          setLoading(false);
          return;
        }
        setAccount(matched);
        if (balRes.ok) {
          const parsedBal = parsePostedBalance((await balRes.json()) as unknown, accountId, matched.currency);
          if (parsedBal) setBalance(parsedBal);
        }
        if (histRes.ok) {
          const parsedHist = parseRetailHistoryPage((await histRes.json()) as unknown);
          if (parsedHist) setHistory(parsedHist.items);
        }
        setLoading(false);
      })
      .catch(() => {
        if (!active) return;
        setError("Tạm thời không kết nối được dịch vụ tài khoản.");
        setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [accountId]);

  if (loading) return <div className="state-box" role="status">Đang tải chi tiết tài khoản…</div>;
  if (error || !account) {
    return (
      <div className="state-box error" role="alert">
        <p>{error ?? "Không tìm thấy tài khoản."}</p>
        <Link className="bank-button secondary" href="/accounts">Quay lại danh sách</Link>
      </div>
    );
  }

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="account-detail-info-title">
        <div className="panel-heading">
          <div>
            <h2 id="account-detail-info-title"><code>{account.maskedAccountNumber}</code></h2>
            <p className="muted-note">{account.accountType} · {account.currency}</p>
          </div>
          <StatusBadge tone={account.status === "ACTIVE" ? "success" : "warning"}>
            {account.status === "ACTIVE" ? "Đang hoạt động" : account.status === "BLOCKED" ? "Đã khóa" : "Đã đóng"}
          </StatusBadge>
        </div>
        <div className="form-grid" style={{ padding: "0 22px 18px" }}>
          <div>
            <p className="muted-note">Số dư đã ghi sổ (Ledger)</p>
            <strong style={{ fontSize: 22 }}>
              {balance
                ? (balance.currency === "VND" ? formatVnd(balance.postedBalance) : `${balance.postedBalance} ${balance.currency}`)
                : "Chưa tải được số dư"}
            </strong>
          </div>
          <div>
            <p className="muted-note">Account ID (UUID)</p>
            <code>{account.accountId}</code>
          </div>
        </div>
        <div className="form-actions" style={{ padding: "0 22px 20px", flexWrap: "wrap" }}>
          <Link className="bank-button" href="/transfers/internal">Chuyển tiền nội bộ</Link>
          <Link className="bank-button secondary" href="/transactions">Xem toàn bộ lịch sử</Link>
          <Link className="bank-button secondary" href="/accounts">Quay lại danh sách</Link>
        </div>
      </section>

      <section className="bank-panel" aria-labelledby="account-recent-transfers-title">
        <div className="panel-heading">
          <h2 id="account-recent-transfers-title">10 giao dịch nội bộ gần nhất</h2>
        </div>
        {history.length === 0 ? (
          <div className="state-box">Chưa có giao dịch chuyển tiền nội bộ nào gắn với tài khoản này.</div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Thời gian</th>
                  <th>Chiều</th>
                  <th>Số tiền</th>
                  <th>Trạng thái</th>
                  <th>Chi tiết</th>
                </tr>
              </thead>
              <tbody>
                {history.map((item) => (
                  <tr key={item.transferId}>
                    <td>{new Date(item.createdAt).toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" })}</td>
                    <td>{item.sourceAccountId === accountId ? "Chuyển đi" : "Nhận về"}</td>
                    <td><strong>{formatVnd(item.amount)}</strong></td>
                    <td>
                      <StatusBadge tone={retailHistoryStatusTone(item.status)}>
                        {retailHistoryStatusLabel(item.status)}
                      </StatusBadge>
                    </td>
                    <td>
                      <Link className="link-button" href={`/transfers/${item.transferId}`}>
                        <code>{item.transferId.slice(0, 8)}…</code>
                      </Link>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
