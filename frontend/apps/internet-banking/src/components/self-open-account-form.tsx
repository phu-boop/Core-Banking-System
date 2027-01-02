"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";

type CreatedAccount = {
  accountId: string;
  accountNumber: string;
  status: string;
  currency: string;
  accountType: string;
};

export function SelfOpenAccountForm() {
  const [accountNumber, setAccountNumber] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [created, setCreated] = useState<CreatedAccount | null>(null);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    setError(null);
    setBusy(true);
    try {
      const response = await fetch("/api/accounts", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Accept: "application/json",
          "Idempotency-Key": `ib-open-${crypto.randomUUID()}`,
        },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify(accountNumber.trim() ? { accountNumber: accountNumber.trim() } : {}),
      });
      const payload = (await response.json().catch(() => null)) as
        | (CreatedAccount & { detail?: string; error?: string })
        | null;
      if (!response.ok) {
        setError(
          response.status === 403
            ? payload?.detail ?? "Hồ sơ chưa được cấp quyền account:create (SELF) để tự mở tài khoản (403)."
            : response.status === 409
              ? "Số tài khoản đã tồn tại hoặc xung đột yêu cầu (409)."
              : payload?.detail ?? "Không thể mở tài khoản lúc này.",
        );
        return;
      }
      if (payload && typeof payload.accountId === "string") {
        setCreated(payload);
        setAccountNumber("");
      }
    } catch {
      setError("Tạm thời không kết nối được Account Service (503).");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="self-open-title">
        <div className="panel-heading">
          <h2 id="self-open-title">Mở tài khoản thanh toán VND</h2>
          <StatusBadge tone="success">SELF-SERVICE</StatusBadge>
        </div>
        <p className="panel-note">
          Hệ thống tự xác định <code>partyId</code> từ hồ sơ định danh của bạn ở server (không nhận từ trình duyệt).
          Yêu cầu grant <code>account:create</code> phạm vi <code>SELF</code>.
        </p>
        <form className="bank-form" onSubmit={(event) => void handleSubmit(event)}>
          <label>
            Số tài khoản mong muốn (tùy chọn)
            <input
              maxLength={64}
              value={accountNumber}
              onChange={(event) => setAccountNumber(event.target.value)}
              placeholder="Để trống để hệ thống tự sinh số tài khoản VND"
            />
          </label>
          <div className="form-actions">
            <button className="bank-button" disabled={busy} type="submit">
              {busy ? "Đang mở tài khoản…" : "Mở tài khoản"}
            </button>
            <Link className="bank-button secondary" href="/accounts">Quay lại danh sách</Link>
          </div>
        </form>
      </section>

      {error ? (
        <section className="bank-panel" role="alert">
          <div className="state-box"><p className="field-error" style={{ margin: 0 }}>{error}</p></div>
        </section>
      ) : null}

      {created ? (
        <section className="bank-panel" role="status">
          <div className="state-box">
            <strong>Đã mở tài khoản thành công</strong>
            <dl className="review-grid" style={{ marginTop: 12 }}>
              <div><dt>Account ID</dt><dd><code>{created.accountId}</code></dd></div>
              <div><dt>Số tài khoản</dt><dd><code>{created.accountNumber}</code></dd></div>
              <div><dt>Loại / Tiền tệ</dt><dd>{created.accountType} · {created.currency}</dd></div>
              <div><dt>Trạng thái</dt><dd><StatusBadge tone="success">{created.status}</StatusBadge></dd></div>
            </dl>
            <div style={{ marginTop: 12 }}>
              <Link className="bank-button secondary" href={`/accounts/${created.accountId}`}>Xem chi tiết tài khoản</Link>
            </div>
          </div>
        </section>
      ) : null}
    </div>
  );
}
