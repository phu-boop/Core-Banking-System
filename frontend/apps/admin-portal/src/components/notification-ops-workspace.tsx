"use client";

import { useState } from "react";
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
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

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
