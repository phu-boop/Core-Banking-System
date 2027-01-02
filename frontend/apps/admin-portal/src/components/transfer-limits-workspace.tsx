"use client";

import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";

type LimitPolicy = {
  operationType: "INTERNAL" | "INTERBANK" | "CORPORATE_OUTBOUND";
  currency: string;
  maxPerTxnAmount: number;
  maxDailyAmount: number;
  feeMode: "FIXED" | "PERCENT";
  feeValue: number;
  minFeeAmount: number;
  maxFeeAmount: number | null;
  updatedBy: string;
  updatedAt: string;
};

type PolicyAuditEntry = {
  auditId: string;
  operationType: string;
  beforeMaxPerTxnAmount: number;
  beforeMaxDailyAmount: number;
  beforeFeeMode: string;
  beforeFeeValue: number;
  afterMaxPerTxnAmount: number;
  afterMaxDailyAmount: number;
  afterFeeMode: string;
  afterFeeValue: number;
  actorSubject: string;
  createdAt: string;
};

function formatVnd(value: number | null): string {
  if (value === null || Number.isNaN(value)) return "—";
  return `${new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 }).format(value)} VND`;
}

function formatDate(value: string): string {
  const parsed = new Date(value);
  return Number.isNaN(parsed.getTime())
    ? value
    : parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

export function TransferLimitsWorkspace() {
  const [policies, setPolicies] = useState<LimitPolicy[]>([]);
  const [loading, setLoading] = useState(true);
  const [editing, setEditing] = useState<LimitPolicy | null>(null);
  const [maxPerTxn, setMaxPerTxn] = useState("");
  const [maxDaily, setMaxDaily] = useState("");
  const [feeMode, setFeeMode] = useState<"FIXED" | "PERCENT">("FIXED");
  const [feeValue, setFeeValue] = useState("");
  const [minFee, setMinFee] = useState("");
  const [maxFee, setMaxFee] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [auditEntries, setAuditEntries] = useState<PolicyAuditEntry[]>([]);
  const [refreshKey, setRefreshKey] = useState(0);

  useEffect(() => {
    let active = true;
    void fetch("/api/transfer-policies/audit", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active || !response.ok) return;
        const data = (await response.json()) as unknown;
        if (active && Array.isArray(data)) setAuditEntries(data as PolicyAuditEntry[]);
      })
      .catch(() => {});
    return () => { active = false; };
  }, [refreshKey]);

  useEffect(() => {
    let active = true;
    void fetch("/api/transfer-policies", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active) return;
        if (!response.ok) {
          setError("Không thể tải cấu hình hạn mức & biểu phí từ Transfer Service.");
          setLoading(false);
          return;
        }
        const data = (await response.json()) as unknown;
        if (!active) return;
        setPolicies(Array.isArray(data) ? (data as LimitPolicy[]) : []);
        setError(null);
        setLoading(false);
      })
      .catch(() => {
        if (active) {
          setError("Tạm thời không kết nối được Transfer Service (503).");
          setLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, [refreshKey]);

  function startEdit(policy: LimitPolicy) {
    setEditing(policy);
    setMaxPerTxn(String(policy.maxPerTxnAmount));
    setMaxDaily(String(policy.maxDailyAmount));
    setFeeMode(policy.feeMode);
    setFeeValue(String(policy.feeValue));
    setMinFee(String(policy.minFeeAmount));
    setMaxFee(policy.maxFeeAmount === null ? "" : String(policy.maxFeeAmount));
    setError(null);
    setNotice(null);
  }

  async function handleSave(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!editing || busy) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const response = await fetch(`/api/transfer-policies/${editing.operationType}`, {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify({
          maxPerTxnAmount: Number(maxPerTxn),
          maxDailyAmount: Number(maxDaily),
          feeMode,
          feeValue: Number(feeValue),
          minFeeAmount: Number(minFee || 0),
          maxFeeAmount: maxFee.trim() === "" ? null : Number(maxFee),
        }),
      });
      if (!response.ok) {
        const payload = (await response.json().catch(() => null)) as { detail?: string } | null;
        setError(
          response.status === 403
            ? "Cần quyền transfer-policy:manage hoặc system:admin để cập nhật hạn mức (403)."
            : payload?.detail ?? "Dữ liệu cấu hình không hợp lệ.",
        );
        return;
      }
      setNotice(`Đã cập nhật chính sách ${editing.operationType}.`);
      setEditing(null);
      setLoading(true);
      setRefreshKey((value) => value + 1);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="limits-table-title">
        <div className="panel-heading">
          <div>
            <h2 id="limits-table-title">Chính sách hạn mức & biểu phí (MVP VND)</h2>
            <p className="panel-note">
              Áp dụng tức thì khi tạo lệnh chuyển tiền trên <code>transfer-service</code> (tính theo ngày múi giờ{" "}
              <code>Asia/Ho_Chi_Minh</code>). Phí hiện được tính toán & hiển thị báo giá minh bạch; hạch toán GL phí riêng
              sẽ kích hoạt khi GL fee account được cấp.
            </p>
          </div>
          <StatusBadge tone="warning">transfer-policy:manage</StatusBadge>
        </div>

        {error ? (
          <div className="state-box" role="alert"><p className="field-error" style={{ margin: 0 }}>{error}</p></div>
        ) : null}
        {notice ? (
          <div className="state-box" role="status"><strong>{notice}</strong></div>
        ) : null}

        {loading ? (
          <div className="state-box" role="status">Đang tải cấu hình…</div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Loại giao dịch</th>
                  <th>Hạn mức / lần</th>
                  <th>Hạn mức / ngày</th>
                  <th>Biểu phí</th>
                  <th>Cập nhật cuối</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {policies.map((policy) => (
                  <tr key={policy.operationType}>
                    <td><strong>{policy.operationType}</strong></td>
                    <td>{formatVnd(policy.maxPerTxnAmount)}</td>
                    <td>{formatVnd(policy.maxDailyAmount)}</td>
                    <td>
                      {policy.feeMode === "FIXED"
                        ? policy.feeValue === 0
                          ? "Miễn phí"
                          : `Cố định ${formatVnd(policy.feeValue)}`
                        : `${policy.feeValue}% (min ${formatVnd(policy.minFeeAmount)}, max ${formatVnd(policy.maxFeeAmount)})`}
                    </td>
                    <td>
                      <div>{formatDate(policy.updatedAt)}</div>
                      <div className="muted-note">{policy.updatedBy}</div>
                    </td>
                    <td>
                      <button className="link-button" type="button" onClick={() => startEdit(policy)}>
                        Chỉnh sửa
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {editing ? (
        <section className="bank-panel" aria-labelledby="limits-edit-title">
          <div className="panel-heading">
            <h2 id="limits-edit-title">Chỉnh sửa chính sách {editing.operationType}</h2>
            <button className="bank-button secondary" type="button" onClick={() => setEditing(null)}>Đóng</button>
          </div>
          <form className="bank-form" onSubmit={(event) => void handleSave(event)}>
            <div className="form-grid">
              <label>
                Hạn mức tối đa / lần (VND)
                <input type="number" step="0.01" min="1" value={maxPerTxn} onChange={(e) => setMaxPerTxn(e.target.value)} required />
              </label>
              <label>
                Hạn mức tối đa / ngày (VND)
                <input type="number" step="0.01" min="1" value={maxDaily} onChange={(e) => setMaxDaily(e.target.value)} required />
              </label>
              <label>
                Cách tính phí
                <select value={feeMode} onChange={(e) => setFeeMode(e.target.value as "FIXED" | "PERCENT")}>
                  <option value="FIXED">FIXED (Cố định VND)</option>
                  <option value="PERCENT">PERCENT (% số tiền)</option>
                </select>
              </label>
              <label>
                {feeMode === "FIXED" ? "Mức phí cố định (VND)" : "Tỷ lệ phí (%)"}
                <input type="number" step={feeMode === "FIXED" ? "0.01" : "0.0001"} min="0" value={feeValue} onChange={(e) => setFeeValue(e.target.value)} required />
              </label>
              <label>
                Phí tối thiểu (VND)
                <input type="number" step="0.01" min="0" value={minFee} onChange={(e) => setMinFee(e.target.value)} required />
              </label>
              <label>
                Phí tối đa (VND, trống = không trần)
                <input type="number" step="0.01" min="0" value={maxFee} onChange={(e) => setMaxFee(e.target.value)} />
              </label>
            </div>
            <div className="form-actions">
              <button className="bank-button" disabled={busy} type="submit">
                {busy ? "Đang lưu…" : "Lưu chính sách"}
              </button>
            </div>
          </form>
        </section>
      ) : null}

      <section className="bank-panel" aria-labelledby="limits-audit-title">
        <div className="panel-heading">
          <h2 id="limits-audit-title">Lịch sử thay đổi chính sách (Before / After)</h2>
          <StatusBadge tone="neutral">{`${auditEntries.length} BẢN GHI`}</StatusBadge>
        </div>
        {auditEntries.length === 0 ? (
          <div className="state-box">Chưa có thay đổi nào được ghi nhận.</div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Thời điểm</th>
                  <th>Loại</th>
                  <th>Hạn mức trước → sau</th>
                  <th>Phí trước → sau</th>
                  <th>Người sửa</th>
                </tr>
              </thead>
              <tbody>
                {auditEntries.map((entry) => (
                  <tr key={entry.auditId}>
                    <td>{formatDate(entry.createdAt)}</td>
                    <td><strong>{entry.operationType}</strong></td>
                    <td>
                      {formatVnd(entry.beforeMaxPerTxnAmount)} / {formatVnd(entry.beforeMaxDailyAmount)}
                      {" → "}
                      <strong>{formatVnd(entry.afterMaxPerTxnAmount)} / {formatVnd(entry.afterMaxDailyAmount)}</strong>
                    </td>
                    <td>
                      {entry.beforeFeeMode} {entry.beforeFeeValue}
                      {" → "}
                      <strong>{entry.afterFeeMode} {entry.afterFeeValue}</strong>
                    </td>
                    <td><code>{entry.actorSubject}</code></td>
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
