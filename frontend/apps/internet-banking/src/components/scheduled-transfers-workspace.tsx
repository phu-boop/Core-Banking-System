"use client";

import Link from "next/link";
import { Fragment, useEffect, useState } from "react";
import type { FormEvent } from "react";
import { formatVnd, parseAccounts, type AccountSummary } from "@corebank/api-contracts";
import { StatusBadge } from "@corebank/ui/status-badge";

type ScheduledItem = {
  scheduleId: string;
  sourceAccountId: string;
  destinationAccountId: string;
  amount: number;
  currency: string;
  frequency: "ONCE" | "DAILY" | "WEEKLY" | "MONTHLY";
  nextRunDate: string;
  note: string | null;
  status: "ACTIVE" | "PAUSED" | "CANCELLED" | "COMPLETED";
  lastExecutedAt?: string | null;
  lastTransferId?: string | null;
  lastError?: string | null;
  attemptCount?: number;
};

function defaultTomorrow() {
  const d = new Date(Date.now() + 86_400_000);
  return d.toISOString().slice(0, 10);
}

export function ScheduledTransfersWorkspace() {
  const [accounts, setAccounts] = useState<AccountSummary[]>([]);
  const [items, setItems] = useState<ScheduledItem[]>([]);
  const [sourceId, setSourceId] = useState("");
  const [destinationId, setDestinationId] = useState("");
  const [amount, setAmount] = useState("");
  const [frequency, setFrequency] = useState<"ONCE" | "DAILY" | "WEEKLY" | "MONTHLY">("MONTHLY");
  const [nextRunDate, setNextRunDate] = useState(defaultTomorrow);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const [editId, setEditId] = useState<string | null>(null);
  const [editDestinationId, setEditDestinationId] = useState("");
  const [editAmount, setEditAmount] = useState("");
  const [editFrequency, setEditFrequency] = useState<ScheduledItem["frequency"]>("MONTHLY");
  const [editNextRunDate, setEditNextRunDate] = useState("");
  const [editNote, setEditNote] = useState("");

  useEffect(() => {
    let active = true;
    void fetch("/api/accounts", { cache: "no-store" })
      .then(async (res) => {
        if (!active || !res.ok) return;
        const parsed = parseAccounts(await res.json());
        if (active && parsed) {
          const vnd = parsed.filter((a) => a.status === "ACTIVE" && a.currency === "VND");
          setAccounts(vnd);
          if (vnd.length > 0) setSourceId((prev) => prev || vnd[0].accountId);
        }
      })
      .catch(() => {});
    return () => { active = false; };
  }, []);

  useEffect(() => {
    let active = true;
    void fetch("/api/transfers/scheduled", { cache: "no-store" })
      .then(async (res) => {
        if (!active) return;
        if (!res.ok) {
          setError("Không thể tải lịch chuyển tiền định kỳ.");
          return;
        }
        const data = (await res.json()) as { items?: ScheduledItem[] };
        if (active) setItems(Array.isArray(data.items) ? data.items : []);
      })
      .catch(() => {
        if (active) setError("Tạm thời không kết nối được Transfer Service.");
      });
    return () => { active = false; };
  }, [tick]);

  async function handleCreate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!sourceId || !destinationId.trim() || !amount.trim() || busy) return;
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const res = await fetch("/api/transfers/scheduled", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify({
          sourceAccountId: sourceId,
          destinationAccountId: destinationId.trim(),
          amount: Number(amount),
          frequency,
          nextRunDate,
          ...(note.trim() ? { note: note.trim() } : {}),
        }),
      });
      if (!res.ok) {
        setError("Không thể tạo lịch chuyển tiền. Kiểm tra Account UUID, số tiền và ngày chạy.");
        return;
      }
      setAmount("");
      setDestinationId("");
      setNote("");
      setNotice("Đã tạo lịch chuyển tiền định kỳ.");
      setTick((v) => v + 1);
    } finally {
      setBusy(false);
    }
  }

  async function setStatus(scheduleId: string, status: "ACTIVE" | "PAUSED" | "CANCELLED") {
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const res = await fetch(`/api/transfers/scheduled/${scheduleId}/status`, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify({ status }),
      });
      if (!res.ok) {
        setError("Không thể cập nhật trạng thái lịch.");
        return;
      }
      setNotice(`Đã chuyển trạng thái lịch sang ${status}.`);
      setTick((v) => v + 1);
    } finally {
      setBusy(false);
    }
  }

  function startEdit(item: ScheduledItem) {
    setEditId(item.scheduleId);
    setEditDestinationId(item.destinationAccountId);
    setEditAmount(String(item.amount));
    setEditFrequency(item.frequency);
    setEditNextRunDate(item.nextRunDate);
    setEditNote(item.note ?? "");
  }

  async function saveEdit(scheduleId: string) {
    if (busy) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch(`/api/transfers/scheduled/${scheduleId}`, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify({
          destinationAccountId: editDestinationId,
          amount: Number(editAmount),
          frequency: editFrequency,
          nextRunDate: editNextRunDate,
          note: editNote,
        }),
      });
      if (!res.ok) {
        setError("Không thể cập nhật lịch chuyển tiền.");
        return;
      }
      setEditId(null);
      setNotice("Đã cập nhật lịch chuyển tiền.");
      setTick((v) => v + 1);
    } finally {
      setBusy(false);
    }
  }

  async function deleteSchedule(scheduleId: string) {
    if (busy) return;
    if (!window.confirm("Xóa lịch chuyển tiền này?")) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch(`/api/transfers/scheduled/${scheduleId}`, {
        method: "DELETE",
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!res.ok) {
        setError("Không thể xóa lịch chuyển tiền.");
        return;
      }
      setEditId(null);
      setNotice("Đã xóa lịch chuyển tiền.");
      setTick((v) => v + 1);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="provisioning-stack">
      <section className="bank-panel">
        <div className="panel-heading">
          <h2>Tạo lịch chuyển tiền tự động (VND)</h2>
          <StatusBadge tone="neutral">SCHEDULED</StatusBadge>
        </div>
        <form className="bank-form" onSubmit={(event) => void handleCreate(event)}>
          <div className="form-grid">
            <label>
              Tài khoản nguồn
              <select value={sourceId} onChange={(e) => setSourceId(e.target.value)} required>
                <option value="">Chọn tài khoản nguồn</option>
                {accounts.map((a) => (
                  <option key={a.accountId} value={a.accountId}>
                    {a.maskedAccountNumber} · {a.accountType}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Account UUID đích
              <input
                value={destinationId}
                onChange={(e) => setDestinationId(e.target.value)}
                placeholder="UUID tài khoản nhận"
                required
              />
            </label>
            <label>
              Số tiền (VND)
              <input
                type="number"
                step="0.01"
                min="1"
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
                required
              />
            </label>
            <label>
              Tần suất
              <select value={frequency} onChange={(e) => setFrequency(e.target.value as ScheduledItem["frequency"])}>
                <option value="ONCE">Một lần (ONCE)</option>
                <option value="DAILY">Hằng ngày (DAILY)</option>
                <option value="WEEKLY">Hằng tuần (WEEKLY)</option>
                <option value="MONTHLY">Hằng tháng (MONTHLY)</option>
              </select>
            </label>
            <label>
              Ngày chạy kế tiếp
              <input type="date" value={nextRunDate} onChange={(e) => setNextRunDate(e.target.value)} required />
            </label>
            <label>
              Ghi chú (tùy chọn)
              <input maxLength={200} value={note} onChange={(e) => setNote(e.target.value)} placeholder="vd: Đóng tiền nhà" />
            </label>
          </div>
          <div className="form-actions">
            <button className="bank-button" disabled={busy} type="submit">Tạo lịch</button>
          </div>
        </form>
      </section>

      {error ? <section className="bank-panel" role="alert"><div className="state-box"><p className="field-error" style={{ margin: 0 }}>{error}</p></div></section> : null}
      {notice ? <section className="bank-panel" role="status"><div className="state-box"><strong>{notice}</strong></div></section> : null}

      <section className="bank-panel">
        <div className="panel-heading">
          <h2>Danh sách lịch chuyển tiền</h2>
          <StatusBadge tone="success">{`${items.length} LỊCH`}</StatusBadge>
        </div>
        {items.length === 0 ? (
          <div className="state-box">Chưa có lịch chuyển tiền định kỳ nào.</div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Ngày chạy</th>
                  <th>Tần suất</th>
                  <th>Đích</th>
                  <th>Số tiền</th>
                  <th>Trạng thái</th>
                  <th>Lần chạy cuối</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {items.map((item) => (
                  <Fragment key={item.scheduleId}>
                  <tr>
                    <td>{item.nextRunDate}</td>
                    <td>{item.frequency}</td>
                    <td>
                      <code>{item.destinationAccountId.slice(0, 8)}…</code>
                      {item.note ? <div className="muted-note">{item.note}</div> : null}
                    </td>
                    <td><strong>{formatVnd(String(item.amount))}</strong></td>
                    <td>
                      <StatusBadge tone={item.status === "ACTIVE" ? "success" : item.status === "PAUSED" ? "warning" : "neutral"}>
                        {item.status}
                      </StatusBadge>
                    </td>
                    <td>
                      {item.lastTransferId ? (
                        <div>
                          <Link className="link-button" href={`/transfers/${item.lastTransferId}`}>
                            {item.lastTransferId.slice(0, 8)}…
                          </Link>
                        </div>
                      ) : null}
                      {item.lastExecutedAt ? (
                        <div className="muted-note">{new Date(item.lastExecutedAt).toLocaleString("vi-VN")}</div>
                      ) : null}
                      {item.lastError ? (
                        <div className="field-error" style={{ fontSize: 12 }}>{item.lastError}</div>
                      ) : !item.lastExecutedAt && !item.lastTransferId ? (
                        <span className="muted-note">Chưa chạy</span>
                      ) : null}
                    </td>
                    <td>
                      <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
                        <button className="link-button" disabled={busy} type="button" onClick={() => startEdit(item)}>Sửa</button>
                        {item.status === "ACTIVE" ? (
                          <button className="link-button" disabled={busy} type="button" onClick={() => void setStatus(item.scheduleId, "PAUSED")}>Tạm dừng</button>
                        ) : item.status === "PAUSED" ? (
                          <button className="link-button" disabled={busy} type="button" onClick={() => void setStatus(item.scheduleId, "ACTIVE")}>Kích hoạt</button>
                        ) : null}
                        {item.status !== "CANCELLED" && item.status !== "COMPLETED" ? (
                          <button className="link-button" disabled={busy} type="button" onClick={() => void setStatus(item.scheduleId, "CANCELLED")}>Hủy</button>
                        ) : null}
                        <button className="link-button" disabled={busy} type="button" onClick={() => void deleteSchedule(item.scheduleId)}>Xóa</button>
                      </div>
                    </td>
                  </tr>
                  {editId === item.scheduleId ? (
                    <tr>
                      <td colSpan={7}>
                        <div className="bank-form" style={{ display: "grid", gap: 12 }}>
                          <div className="form-grid">
                            <label>
                              Account UUID đích
                              <input value={editDestinationId} onChange={(e) => setEditDestinationId(e.target.value)} required />
                            </label>
                            <label>
                              Số tiền (VND)
                              <input type="number" min="1" step="0.01" value={editAmount} onChange={(e) => setEditAmount(e.target.value)} required />
                            </label>
                            <label>
                              Tần suất
                              <select value={editFrequency} onChange={(e) => setEditFrequency(e.target.value as ScheduledItem["frequency"])}>
                                <option value="ONCE">Một lần</option>
                                <option value="DAILY">Hằng ngày</option>
                                <option value="WEEKLY">Hằng tuần</option>
                                <option value="MONTHLY">Hằng tháng</option>
                              </select>
                            </label>
                            <label>
                              Ngày chạy kế tiếp
                              <input type="date" value={editNextRunDate} onChange={(e) => setEditNextRunDate(e.target.value)} required />
                            </label>
                            <label>
                              Ghi chú
                              <input maxLength={200} value={editNote} onChange={(e) => setEditNote(e.target.value)} />
                            </label>
                          </div>
                          <div className="form-actions">
                            <button className="bank-button" disabled={busy} type="button" onClick={() => void saveEdit(item.scheduleId)}>Lưu thay đổi</button>
                            <button className="bank-button secondary" disabled={busy} type="button" onClick={() => setEditId(null)}>Hủy</button>
                          </div>
                        </div>
                      </td>
                    </tr>
                  ) : null}
                  </Fragment>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
