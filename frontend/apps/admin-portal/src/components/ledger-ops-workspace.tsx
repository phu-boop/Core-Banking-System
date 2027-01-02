"use client";

import { useState } from "react";
import type { FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";
import { isUuid } from "@corebank/api-contracts/account-opening";

type JournalLine = {
  accountId: string;
  direction?: string;
  side?: string;
  amount: string | number;
  currency?: string;
};

type JournalRecord = {
  journalId: string;
  transactionId: string;
  operationKey?: string;
  currency?: string;
  status?: string;
  reversalOfJournalId?: string | null;
  postedAt?: string;
  createdAt?: string;
  lines?: JournalLine[];
  entries?: JournalLine[];
};

function formatDate(value?: string): string {
  if (!value) return "—";
  const parsed = new Date(value);
  return Number.isNaN(parsed.getTime())
    ? value
    : parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "medium" });
}

export function LedgerOpsWorkspace() {
  const [lookupMode, setLookupMode] = useState<"journal" | "operation">("journal");
  const [lookupValue, setLookupValue] = useState("");
  const [journal, setJournal] = useState<JournalRecord | null>(null);
  const [reasonCode, setReasonCode] = useState("");
  const [balanceAccountId, setBalanceAccountId] = useState("");
  const [balanceResult, setBalanceResult] = useState<{
    accountId: string;
    balance?: string | number;
    postedBalance?: string | number;
    currency?: string;
    asOf?: string;
  } | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  async function handleLookup(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setNotice(null);
    const trimmed = lookupValue.trim();
    if (lookupMode === "journal" && !isUuid(trimmed)) {
      setError("Journal ID phải là UUID hợp lệ.");
      return;
    }
    if (!trimmed) {
      setError("Vui lòng nhập giá trị cần tra cứu.");
      return;
    }
    setBusy(true);
    try {
      const path = lookupMode === "journal"
        ? `/api/ledger/journals/${trimmed}`
        : `/api/ledger/operations/${encodeURIComponent(trimmed)}`;
      const response = await fetch(path, { credentials: "same-origin", cache: "no-store" });
      if (!response.ok) {
        setJournal(null);
        setError(
          response.status === 403
            ? "Tài khoản thiếu quyền ledger-service:ledger-journal-reader (403)."
            : response.status === 404
              ? "Không tìm thấy bút toán Ledger (404)."
              : "Không thể tra cứu bút toán lúc này.",
        );
        return;
      }
      setJournal((await response.json()) as JournalRecord);
    } finally {
      setBusy(false);
    }
  }

  async function handleReverse(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!journal || busy) return;
    if (!reasonCode.trim()) {
      setError("Vui lòng nhập mã lý do đảo bút toán (reasonCode).");
      return;
    }
    if (!window.confirm(`Xác nhận đảo bút toán bất biến ${journal.journalId}?`)) return;
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const response = await fetch(`/api/ledger/journals/${journal.journalId}/reversals`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify({
          transactionId: journal.transactionId,
          reasonCode: reasonCode.trim(),
          operationKey: `rev-${journal.journalId}-${Date.now()}`,
        }),
      });
      if (!response.ok) {
        setError(
          response.status === 403
            ? "Đảo bút toán yêu cầu quyền ledger-service:ledger-journal-reverser (403)."
            : response.status === 409
              ? "Bút toán đã được đảo hoặc xung đột operationKey (409)."
              : "Không thể đảo bút toán lúc này.",
        );
        return;
      }
      const reversed = (await response.json()) as JournalRecord;
      setNotice(`Đã tạo bút toán đảo ${reversed.journalId}.`);
      setReasonCode("");
      setJournal(reversed);
    } finally {
      setBusy(false);
    }
  }

  async function handleBalanceLookup(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setNotice(null);
    const trimmed = balanceAccountId.trim();
    if (!isUuid(trimmed)) {
      setError("Account ID phải là UUID hợp lệ.");
      return;
    }
    setBusy(true);
    try {
      const response = await fetch(`/api/ledger/accounts/${trimmed}/balance`, {
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setBalanceResult(null);
        setError(
          response.status === 403
            ? "Cần quyền ledger-service:ledger-balance-reader để xem số dư Ledger (403)."
            : response.status === 404
              ? "Không tìm thấy số dư Ledger cho tài khoản này (404)."
              : "Không thể tra cứu số dư Ledger.",
        );
        return;
      }
      setBalanceResult((await response.json()) as {
        accountId: string;
        balance?: string | number;
        postedBalance?: string | number;
        currency?: string;
        asOf?: string;
      });
    } finally {
      setBusy(false);
    }
  }

  const lines = journal?.lines ?? journal?.entries ?? [];

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="ledger-balance-title">
        <div className="panel-heading">
          <h2 id="ledger-balance-title">Đối chiếu số dư Ledger theo Account ID</h2>
          <StatusBadge tone="neutral">ledger-balance-reader</StatusBadge>
        </div>
        <form className="bank-form" onSubmit={(event) => void handleBalanceLookup(event)} noValidate>
          <div style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap" }}>
            <input
              style={{ flex: "1 1 320px" }}
              placeholder="Nhập UUID accountId"
              value={balanceAccountId}
              onChange={(event) => setBalanceAccountId(event.target.value)}
              required
            />
            <button className="bank-button secondary" disabled={busy} type="submit">
              Kiểm tra số dư
            </button>
          </div>
        </form>
        {balanceResult ? (
          <div className="form-grid" style={{ padding: "0 22px 20px" }}>
            <div><p className="muted-note">Account ID</p><code>{balanceResult.accountId}</code></div>
            <div><p className="muted-note">Số dư đã ghi sổ</p><strong>{String(balanceResult.postedBalance ?? balanceResult.balance ?? "0")} {balanceResult.currency ?? "VND"}</strong></div>
            <div><p className="muted-note">Thời điểm</p><span>{formatDate(balanceResult.asOf)}</span></div>
          </div>
        ) : null}
      </section>

      <section className="bank-panel" aria-labelledby="ledger-lookup-title">
        <div className="panel-heading">
          <h2 id="ledger-lookup-title">Tra cứu bút toán Ledger</h2>
          <StatusBadge tone="warning">ledger-journal-reader</StatusBadge>
        </div>
        <form className="bank-form" onSubmit={(event) => void handleLookup(event)} noValidate>
          <div style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap" }}>
            <select
              value={lookupMode}
              onChange={(event) => setLookupMode(event.target.value as "journal" | "operation")}
            >
              <option value="journal">Theo Journal ID (UUID)</option>
              <option value="operation">Theo Operation Key</option>
            </select>
            <input
              style={{ flex: "1 1 320px" }}
              placeholder={lookupMode === "journal" ? "Nhập UUID journalId" : "Nhập operationKey"}
              value={lookupValue}
              onChange={(event) => setLookupValue(event.target.value)}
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
          <div className="state-box"><p className="field-error" style={{ margin: 0 }}>{error}</p></div>
        </section>
      ) : null}
      {notice ? (
        <section className="bank-panel" role="status">
          <div className="state-box"><strong>{notice}</strong></div>
        </section>
      ) : null}

      {journal ? (
        <>
          <section className="bank-panel" aria-labelledby="ledger-detail-title">
            <div className="panel-heading">
              <h2 id="ledger-detail-title">Chi tiết bút toán</h2>
              <StatusBadge tone="success">{journal.status ?? "POSTED"}</StatusBadge>
            </div>
            <div className="form-grid" style={{ padding: "0 22px 18px" }}>
              <div><p className="muted-note">Journal ID</p><code>{journal.journalId}</code></div>
              <div><p className="muted-note">Transaction ID</p><code>{journal.transactionId}</code></div>
              <div><p className="muted-note">Operation Key</p><code>{journal.operationKey ?? "—"}</code></div>
              <div><p className="muted-note">Đảo của Journal</p><code>{journal.reversalOfJournalId ?? "—"}</code></div>
              <div><p className="muted-note">Thời gian ghi sổ</p><span>{formatDate(journal.postedAt ?? journal.createdAt)}</span></div>
            </div>
            {lines.length > 0 ? (
              <div className="data-table-scroll">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Account ID</th>
                      <th>Chiều (Debit/Credit)</th>
                      <th>Số tiền</th>
                      <th>Tiền tệ</th>
                    </tr>
                  </thead>
                  <tbody>
                    {lines.map((line, idx) => (
                      <tr key={`${line.accountId}-${idx}`}>
                        <td><code>{line.accountId}</code></td>
                        <td><strong>{line.direction ?? line.side ?? "—"}</strong></td>
                        <td>{String(line.amount)}</td>
                        <td>{line.currency ?? journal.currency ?? "VND"}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : null}
          </section>

          <section className="bank-panel" aria-labelledby="ledger-reversal-title">
            <div className="panel-heading">
              <h2 id="ledger-reversal-title">Đảo bút toán (Reversal Entry)</h2>
              <StatusBadge tone="danger">ledger-journal-reverser</StatusBadge>
            </div>
            <p className="panel-note">
              Bút toán đã ghi sổ là bất biến — chỉ sửa sai bằng cách tạo bút toán đảo ngược (không sửa/xóa bản ghi gốc).
            </p>
            <form className="bank-form" onSubmit={(event) => void handleReverse(event)} noValidate>
              <div style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap" }}>
                <input
                  style={{ flex: "1 1 280px" }}
                  maxLength={64}
                  placeholder="Mã lý do đảo (vd: DUPLICATE_POSTING)"
                  value={reasonCode}
                  onChange={(event) => setReasonCode(event.target.value)}
                  required
                />
                <button className="bank-button" disabled={busy || Boolean(journal.reversalOfJournalId)} type="submit">
                  Tạo bút toán đảo
                </button>
              </div>
            </form>
          </section>
        </>
      ) : null}
    </div>
  );
}
