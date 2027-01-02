"use client";

import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";
import { isUuid } from "@corebank/api-contracts/account-opening";

type NotificationDetail = {
  notificationId: string;
  notificationKey: string;
  recipientRef: string;
  templateCode: string;
  channel: string;
  correlationId: string;
  status: string;
  createdAt: string;
  updatedAt: string;
};

type NotificationAttempt = {
  attemptId: string;
  notificationId: string;
  attemptNumber: number;
  status: string;
  providerReference: string | null;
  errorCode: string | null;
  attemptedAt: string;
};

function formatDate(value: string): string {
  const parsed = new Date(value);
  return Number.isNaN(parsed.getTime())
    ? value
    : parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "medium" });
}

export function NotificationOpsWorkspace() {
  const [lookupId, setLookupId] = useState("");
  const [notification, setNotification] = useState<NotificationDetail | null>(null);
  const [attempts, setAttempts] = useState<NotificationAttempt[]>([]);
  const [recipientRef, setRecipientRef] = useState("");
  const [templateCode, setTemplateCode] = useState("OPS_TEST_EMAIL");
  const [channel, setChannel] = useState("EMAIL");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [listItems, setListItems] = useState<NotificationDetail[]>([]);
  const [listPage, setListPage] = useState(0);
  const [listSize] = useState(50);
  const [listTotal, setListTotal] = useState(0);
  const [filterStatus, setFilterStatus] = useState("");
  const [filterChannel, setFilterChannel] = useState("");
  const [filterTemplate, setFilterTemplate] = useState("");

  useEffect(() => {
    let active = true;
    const qs = new URLSearchParams({
      page: String(listPage),
      size: String(listSize),
      ...(filterStatus ? { status: filterStatus } : {}),
      ...(filterChannel ? { channel: filterChannel } : {}),
      ...(filterTemplate ? { templateCode: filterTemplate } : {}),
    });
    void fetch(`/api/notifications?${qs}`, { cache: "no-store", credentials: "same-origin" })
      .then(async (res) => {
        if (!res.ok) throw new Error("list_failed");
        const payload = await res.json() as { items?: NotificationDetail[]; total?: number };
        if (active) {
          setListItems(Array.isArray(payload.items) ? payload.items : []);
          setListTotal(typeof payload.total === "number" ? payload.total : 0);
        }
      })
      .catch(() => {
        if (active) {
          setListItems([]);
          setListTotal(0);
        }
      });
    return () => { active = false; };
  }, [filterStatus, filterChannel, filterTemplate, listPage, listSize]);

  async function loadNotification(id: string) {
    const [detailRes, attemptsRes] = await Promise.all([
      fetch(`/api/notifications/${id}`, { credentials: "same-origin", cache: "no-store" }),
      fetch(`/api/notifications/${id}/attempts`, { credentials: "same-origin", cache: "no-store" }),
    ]);
    if (!detailRes.ok) {
      setNotification(null);
      setAttempts([]);
      setError(
        detailRes.status === 403
          ? "Token cần scope SCOPE_notifications.write để truy cập /internal/notifications (403)."
          : detailRes.status === 404
            ? "Không tìm thấy notification với UUID này (404)."
            : "Không thể tải thông tin notification.",
      );
      return;
    }
    const detail = (await detailRes.json()) as NotificationDetail;
    setNotification(detail);
    if (attemptsRes.ok) {
      const list = (await attemptsRes.json()) as NotificationAttempt[];
      setAttempts(Array.isArray(list) ? list : []);
    } else {
      setAttempts([]);
    }
  }

  async function handleLookup(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setNotice(null);
    const trimmed = lookupId.trim();
    if (!isUuid(trimmed)) {
      setError("Notification ID phải là UUID hợp lệ.");
      return;
    }
    setBusy(true);
    try {
      await loadNotification(trimmed);
    } finally {
      setBusy(false);
    }
  }

  async function handleCreate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!recipientRef.trim() || !templateCode.trim() || busy) return;
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const response = await fetch("/api/notifications", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify({
          recipientRef: recipientRef.trim(),
          templateCode: templateCode.trim(),
          channel,
        }),
      });
      if (!response.ok) {
        setError(
          response.status === 403
            ? "Tạo thông báo yêu cầu SCOPE_notifications.write (403)."
            : "Không thể tạo thông báo thủ công.",
        );
        return;
      }
      const created = (await response.json()) as NotificationDetail;
      setNotice(`Đã tạo notification ${created.notificationId}.`);
      setLookupId(created.notificationId);
      setRecipientRef("");
      await loadNotification(created.notificationId);
    } finally {
      setBusy(false);
    }
  }

  async function handleDeliver() {
    if (!notification || busy) return;
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const response = await fetch(`/api/notifications/${notification.notificationId}/deliver`, {
        method: "POST",
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setError(
          response.status === 403
            ? "Gửi lại yêu cầu SCOPE_notifications.write (403)."
            : "Không thể kích hoạt gửi lại notification.",
        );
        return;
      }
      setNotice("Đã kích hoạt gửi lại notification.");
      await loadNotification(notification.notificationId);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="notif-lookup-title">
        <div className="panel-heading">
          <h2 id="notif-lookup-title">Tra cứu gửi thông báo / OTP</h2>
          <StatusBadge tone="warning">SCOPE_notifications.write</StatusBadge>
        </div>
        <p className="panel-note">
          Tra cứu trạng thái gửi email/OTP, lịch sử attempts và kích hoạt gửi lại (deliver) trên{" "}
          <code>notification-service</code>.
        </p>
        <form className="bank-form" onSubmit={(event) => void handleLookup(event)} noValidate>
          <div style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap" }}>
            <input
              aria-label="Notification ID"
              style={{ flex: "1 1 320px" }}
              placeholder="Nhập UUID notificationId"
              value={lookupId}
              onChange={(event) => setLookupId(event.target.value)}
              required
            />
            <button className="bank-button" disabled={busy} type="submit">
              {busy ? "Đang tải…" : "Tra cứu"}
            </button>
          </div>
        </form>
      </section>

      <section className="bank-panel" aria-labelledby="notif-create-title">
        <div className="panel-heading">
          <h2 id="notif-create-title">Tạo / gửi thử thông báo thủ công</h2>
          <StatusBadge tone="neutral">POST /internal/notifications</StatusBadge>
        </div>
        <form className="bank-form" onSubmit={(event) => void handleCreate(event)}>
          <div className="form-grid">
            <label>
              Recipient Ref (userId / email)
              <input
                value={recipientRef}
                onChange={(event) => setRecipientRef(event.target.value)}
                placeholder="vd: user@example.com hoặc UUID"
                required
              />
            </label>
            <label>
              Template Code
              <input
                value={templateCode}
                onChange={(event) => setTemplateCode(event.target.value)}
                required
              />
            </label>
            <label>
              Kênh gửi
              <select value={channel} onChange={(event) => setChannel(event.target.value)}>
                <option value="EMAIL">EMAIL</option>
                <option value="IN_APP">IN_APP</option>
                <option value="SMS">SMS</option>
              </select>
            </label>
          </div>
          <div className="form-actions">
            <button className="bank-button" disabled={busy} type="submit">
              Tạo thông báo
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

      <section className="bank-panel" aria-labelledby="notif-list-title">
        <div className="panel-heading">
          <h2 id="notif-list-title">Danh sách Notification</h2>
          <StatusBadge tone="neutral">{`${listTotal} RECORDS`}</StatusBadge>
        </div>
        <div className="form-grid" style={{ padding: "0 22px 18px" }}>
          <label>
            Trạng thái
            <select value={filterStatus} onChange={(event) => { setListPage(0); setFilterStatus(event.target.value); }}>
              <option value="">Tất cả</option>
              <option value="REQUESTED">REQUESTED</option>
              <option value="DELIVERED">DELIVERED</option>
              <option value="SENT">SENT</option>
              <option value="FAILED">FAILED</option>
              <option value="UNRESOLVED">UNRESOLVED</option>
            </select>
          </label>
          <label>
            Kênh
            <select value={filterChannel} onChange={(event) => { setListPage(0); setFilterChannel(event.target.value); }}>
              <option value="">Tất cả</option>
              <option value="IN_APP">IN_APP</option>
              <option value="EMAIL">EMAIL</option>
              <option value="SMS">SMS</option>
            </select>
          </label>
          <label>
            Template
            <input value={filterTemplate} onChange={(event) => { setListPage(0); setFilterTemplate(event.target.value); }} placeholder="vd: P2P_RECEIVED" />
          </label>
        </div>
        {listItems.length === 0 ? (
          <div className="state-box">Không có notification phù hợp.</div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Notification ID</th>
                  <th>Template</th>
                  <th>Kênh</th>
                  <th>Trạng thái</th>
                  <th>Recipient</th>
                  <th>Tạo lúc</th>
                </tr>
              </thead>
              <tbody>
                {listItems.map((item) => (
                  <tr key={item.notificationId}>
                    <td><button className="link-button" type="button" onClick={() => { setLookupId(item.notificationId); void loadNotification(item.notificationId); }}>{item.notificationId.slice(0, 8)}…</button></td>
                    <td>{item.templateCode}</td>
                    <td>{item.channel}</td>
                    <td><StatusBadge tone={item.status === "DELIVERED" || item.status === "SENT" ? "success" : "neutral"}>{item.status}</StatusBadge></td>
                    <td><code>{item.recipientRef}</code></td>
                    <td>{formatDate(item.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div className="form-actions" style={{ padding: "12px 22px" }}>
          <button className="bank-button secondary" type="button" disabled={listPage === 0} onClick={() => setListPage((value) => Math.max(0, value - 1))}>Trước</button>
          <span className="muted-note">Trang {listPage + 1}</span>
          <button className="bank-button secondary" type="button" disabled={(listPage + 1) * listSize >= listTotal} onClick={() => setListPage((value) => value + 1)}>Sau</button>
        </div>
      </section>

      {notification ? (
        <>
          <section className="bank-panel" aria-labelledby="notif-detail-title">
            <div className="panel-heading">
              <h2 id="notif-detail-title">Chi tiết Notification</h2>
              <StatusBadge tone={notification.status === "SENT" ? "success" : "warning"}>
                {notification.status}
              </StatusBadge>
            </div>
            <div className="form-grid" style={{ padding: "0 22px 18px" }}>
              <div><p className="muted-note">Template / Channel</p><strong>{notification.templateCode} · {notification.channel}</strong></div>
              <div><p className="muted-note">Notification Key</p><code>{notification.notificationKey}</code></div>
              <div><p className="muted-note">Recipient Ref</p><code>{notification.recipientRef}</code></div>
              <div><p className="muted-note">Correlation ID</p><code>{notification.correlationId}</code></div>
              <div><p className="muted-note">Tạo lúc</p><span>{formatDate(notification.createdAt)}</span></div>
              <div><p className="muted-note">Cập nhật lúc</p><span>{formatDate(notification.updatedAt)}</span></div>
            </div>
            <div className="form-actions" style={{ padding: "0 22px 20px" }}>
              <button className="bank-button" disabled={busy} onClick={() => void handleDeliver()} type="button">
                Gửi lại (Deliver)
              </button>
            </div>
          </section>

          <section className="bank-panel" aria-labelledby="notif-attempts-title">
            <div className="panel-heading">
              <h2 id="notif-attempts-title">Lịch sử gửi (Attempts)</h2>
              <StatusBadge tone="neutral">{`${attempts.length} ATTEMPTS`}</StatusBadge>
            </div>
            {attempts.length === 0 ? (
              <div className="state-box">Chưa có lượt gửi nào được ghi nhận.</div>
            ) : (
              <div className="data-table-scroll">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Lần thử</th>
                      <th>Trạng thái</th>
                      <th>Provider Reference</th>
                      <th>Mã lỗi</th>
                      <th>Thời điểm</th>
                    </tr>
                  </thead>
                  <tbody>
                    {attempts.map((attempt) => (
                      <tr key={attempt.attemptId}>
                        <td>#{attempt.attemptNumber}</td>
                        <td><StatusBadge tone={attempt.status === "SENT" ? "success" : "danger"}>{attempt.status}</StatusBadge></td>
                        <td><code>{attempt.providerReference ?? "—"}</code></td>
                        <td><code>{attempt.errorCode ?? "—"}</code></td>
                        <td>{formatDate(attempt.attemptedAt)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      ) : null}
    </div>
  );
}
