"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { parseAccounts, parseRetailTransfer, type AccountSummary, type RetailTransfer } from "@corebank/api-contracts";
import { StatusBadge } from "@corebank/ui/status-badge";

type SavedBeneficiary = {
  beneficiaryId: string;
  nickname: string;
  beneficiaryType: "INTERNAL" | "INTERBANK";
  destinationReference: string;
};

type RecipientSummary = {
  accountId: string;
  maskedAccountNumber: string;
  accountType: string;
  currency: string;
  status: string;
  eligible: boolean;
};

type FeeQuote = {
  feeAmount: number;
  maxPerTxnAmount: number;
  withinPerTxnLimit: boolean;
};

export function P2pTransferForm() {
  const [accounts, setAccounts] = useState<AccountSummary[]>([]);
  const [beneficiaries, setBeneficiaries] = useState<SavedBeneficiary[]>([]);
  const [sourceId, setSourceId] = useState("");
  const [destinationId, setDestinationId] = useState("");
  const [amount, setAmount] = useState("");
  const [payloadInput, setPayloadInput] = useState("");
  const [recipient, setRecipient] = useState<RecipientSummary | null>(null);
  const [feeQuote, setFeeQuote] = useState<FeeQuote | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [transfer, setTransfer] = useState<RetailTransfer | null>(null);
  const idempotency = useRef<{ fingerprint: string; key: string } | null>(null);
  const P2P_STORAGE_KEY = "cb:pending-p2p-transfer";

  useEffect(() => {
    try {
      const saved = window.sessionStorage.getItem(P2P_STORAGE_KEY);
      if (saved) {
        const parsed = JSON.parse(saved) as { fingerprint?: string; key?: string };
        if (typeof parsed.fingerprint === "string" && typeof parsed.key === "string") {
          idempotency.current = { fingerprint: parsed.fingerprint, key: parsed.key };
        }
      }
    } catch {
      // sessionStorage may be unavailable.
    }
  }, []);

  useEffect(() => {
    let active = true;
    const params = new URLSearchParams(window.location.search);
    const toParam = params.get("to")?.trim();
    const amountParam = params.get("amount")?.trim();
    void fetch("/api/accounts", { cache: "no-store" })
      .then(async (res) => {
        if (!active || !res.ok) return;
        const parsed = parseAccounts(await res.json());
        if (active && parsed) {
          const vnd = parsed.filter((a) => a.status === "ACTIVE" && a.currency === "VND");
          setAccounts(vnd);
          if (vnd.length > 0) setSourceId(vnd[0].accountId);
          if (toParam) setDestinationId(toParam);
          if (amountParam) setAmount(amountParam);
        }
      })
      .catch(() => {});
    void fetch("/api/beneficiaries", { cache: "no-store" })
      .then(async (res) => {
        if (!active || !res.ok) return;
        const data = (await res.json()) as { items?: SavedBeneficiary[] };
        if (active && Array.isArray(data.items)) {
          setBeneficiaries(data.items.filter((b) => b.beneficiaryType === "INTERNAL"));
        }
      })
      .catch(() => {});
    return () => { active = false; };
  }, []);

  useEffect(() => {
    const valid = /^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/.test(amount.trim()) && Number(amount.trim()) > 0;
    if (!valid) return;
    let active = true;
    const timer = setTimeout(() => {
      const qs = new URLSearchParams({ operationType: "INTERNAL", amount: amount.trim() }).toString();
      void fetch(`/api/transfers/policies/quote?${qs}`, { cache: "no-store" })
        .then(async (res) => {
          if (!active || !res.ok) return;
          const data = (await res.json()) as FeeQuote;
          if (active && typeof data.feeAmount === "number") setFeeQuote(data);
        })
        .catch(() => {});
    }, 300);
    return () => { active = false; clearTimeout(timer); };
  }, [amount]);

  async function verifyRecipient() {
    const id = destinationId.trim();
    if (!id) return;
    setError(null);
    setRecipient(null);
    setBusy(true);
    try {
      const res = await fetch(`/api/transfers/p2p/recipients/${encodeURIComponent(id)}`, {
        cache: "no-store",
      });
      if (!res.ok) {
        setError(res.status === 404 ? "Không tìm thấy tài khoản nhận." : "Không thể kiểm tra tài khoản nhận.");
        return;
      }
      setRecipient((await res.json()) as RecipientSummary);
    } finally {
      setBusy(false);
    }
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy || !sourceId || !destinationId.trim() || !amount.trim()) return;
    setError(null);
    const body = { sourceAccountId: sourceId, destinationAccountId: destinationId.trim(), amount: amount.trim() };
    const fingerprint = JSON.stringify(body);
    if (idempotency.current?.fingerprint !== fingerprint) {
      idempotency.current = { fingerprint, key: `p2p-${crypto.randomUUID()}` };
      try {
        window.sessionStorage.setItem(P2P_STORAGE_KEY, JSON.stringify(idempotency.current));
      } catch {
        // Ignore storage errors.
      }
    }
    setBusy(true);
    try {
      const res = await fetch("/api/transfers/p2p", {
        method: "POST",
        headers: { "Content-Type": "application/json", "Idempotency-Key": idempotency.current.key },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify(body),
      });
      const payload = (await res.json().catch(() => null)) as unknown;
      if (!res.ok) {
        setError(
          res.status === 403
            ? "Thiếu quyền chuyển tiền P2P (transfer:submit SELF / account / branch)."
            : res.status === 400
              ? "Dữ liệu chưa hợp lệ hoặc vượt hạn mức chuyển tiền."
              : "Chưa nhận được xác nhận chuyển tiền P2P. Không tạo giao dịch trùng.",
        );
        return;
      }
      const parsed = parseRetailTransfer(payload);
      if (parsed) {
        setTransfer(parsed);
        idempotency.current = null;
        if (parsed.status === "SETTLED" || parsed.status === "FAILED") {
          try { window.sessionStorage.removeItem(P2P_STORAGE_KEY); } catch { /* ignore */ }
        }
      } else {
        setError("Phản hồi không hợp lệ từ Transfer Service.");
      }
    } finally {
      setBusy(false);
    }
  }

  if (transfer) {
    return (
      <section className="bank-panel">
        <div className="panel-heading">
          <h2>Kết quả chuyển tiền P2P</h2>
          <StatusBadge tone={transfer.status === "SETTLED" ? "success" : "warning"}>{transfer.status}</StatusBadge>
        </div>
        <dl className="review-grid" style={{ padding: "0 22px 18px" }}>
          <div><dt>Mã chuyển tiền</dt><dd><code>{transfer.transferId}</code></dd></div>
          <div><dt>Mã giao dịch</dt><dd><code>{transfer.transactionId}</code></dd></div>
          <div><dt>Ledger Journal</dt><dd><code>{transfer.ledgerJournalId ?? "—"}</code></dd></div>
        </dl>
        <div className="form-actions" style={{ padding: "0 22px 20px" }}>
          <Link className="bank-button" href={`/transfers/${transfer.transferId}`}>Xem / In biên lai</Link>
          <button className="bank-button secondary" type="button" onClick={() => { setTransfer(null); setRecipient(null); setAmount(""); }}>
            Tạo lệnh khác
          </button>
        </div>
      </section>
    );
  }

  return (
    <section className="bank-panel">
      <div className="panel-heading">
        <h2>Chuyển tiền nội bộ sang tài khoản khác (P2P)</h2>
        <StatusBadge tone="success">VND ONLY</StatusBadge>
      </div>
      <form className="bank-form" onSubmit={(event) => void handleSubmit(event)}>
        <div className="form-grid">
          <label>
            Tài khoản nguồn
            <select value={sourceId} onChange={(e) => setSourceId(e.target.value)} required>
              <option value="">Chọn tài khoản nguồn</option>
              {accounts.map((a) => (
                <option key={a.accountId} value={a.accountId}>
                  {a.maskedAccountNumber} · {a.accountType} · {a.currency}
                </option>
              ))}
            </select>
          </label>
          <label>
            Chọn nhanh từ danh bạ thụ hưởng
            <select
              defaultValue=""
              onChange={(e) => {
                if (e.target.value) {
                  setDestinationId(e.target.value);
                  setRecipient(null);
                }
              }}
            >
              <option value="">— {beneficiaries.length > 0 ? "Chọn người nhận" : "Chưa có thụ hưởng nội bộ"} —</option>
              {beneficiaries.map((b) => (
                <option key={b.beneficiaryId} value={b.destinationReference}>
                  {b.nickname} ({b.destinationReference.slice(0, 8)}…)
                </option>
              ))}
            </select>
          </label>
          <label className="full-row">
            Dán mã nhận tiền nhanh (<code>CBS-PAY|accountId|amount|VND</code>)
            <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
              <input
                style={{ flex: "1 1 300px" }}
                value={payloadInput}
                onChange={(e) => setPayloadInput(e.target.value)}
                placeholder="CBS-PAY|...|...|VND"
              />
              <button
                className="bank-button secondary"
                type="button"
                onClick={() => {
                  const parts = payloadInput.trim().split("|");
                  if (parts[0] === "CBS-PAY" && parts[1]) {
                    setDestinationId(parts[1].trim());
                    if (parts[2] && Number(parts[2]) > 0) setAmount(parts[2].trim());
                    setRecipient(null);
                    setError(null);
                  } else {
                    setError("Mã nhận tiền không đúng định dạng CBS-PAY|accountId|amount|VND.");
                  }
                }}
              >
                Nạp từ mã
              </button>
            </div>
          </label>
          <label className="full-row">
            Account UUID người nhận
            <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
              <input
                style={{ flex: "1 1 300px" }}
                value={destinationId}
                onChange={(e) => { setDestinationId(e.target.value); setRecipient(null); }}
                placeholder="Nhập UUID tài khoản VND đích"
                required
              />
              <button className="bank-button secondary" disabled={busy || !destinationId.trim()} type="button" onClick={() => void verifyRecipient()}>
                Kiểm tra tài khoản
              </button>
            </div>
          </label>
          {recipient ? (
            <div className="state-box full-row" role="status">
              <StatusBadge tone={recipient.eligible ? "success" : "danger"}>
                {recipient.eligible ? "HỢP LỆ" : "KHÔNG HỢP LỆ"}
              </StatusBadge>{" "}
              <strong>{recipient.maskedAccountNumber}</strong> · {recipient.accountType} · {recipient.currency} · {recipient.status}
            </div>
          ) : null}
          <label>
            Số tiền (VND)
            <input
              inputMode="decimal"
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
              placeholder="vd: 250000"
              required
            />
            {feeQuote ? (
              <small className={feeQuote.withinPerTxnLimit ? "muted-note" : "amount-error"}>
                Phí dự kiến: {new Intl.NumberFormat("vi-VN").format(feeQuote.feeAmount)} VND · Hạn mức/lần:{" "}
                {new Intl.NumberFormat("vi-VN").format(feeQuote.maxPerTxnAmount)} VND
              </small>
            ) : null}
          </label>
        </div>
        {error ? <p className="field-error" role="alert">{error}</p> : null}
        <div className="form-actions">
          <button className="bank-button" disabled={busy} type="submit">
            {busy ? "Đang gửi…" : "Chuyển tiền P2P"}
          </button>
          <Link className="bank-button secondary" href="/transfers/internal">Chuyển giữa TK của tôi</Link>
        </div>
      </form>
    </section>
  );
}
