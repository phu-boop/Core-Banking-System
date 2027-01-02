"use client";

import { useEffect, useState } from "react";
import { STAFF_INBOX_UPDATED_EVENT } from "@corebank/ui/staff-unread-badge";
import { StatusBadge } from "@corebank/ui/status-badge";

type InboxItem = {
  notificationId: string;
  templateCode: string;
  resourceType: string;
  resourceId: string;
  failureCode: string;
  correlationId: string;
  createdAt: string;
  readAt: string | null;
};

function formatDate(value: string): string {
  const parsed = new Date(value);
  return Number.isNaN(parsed.getTime())
    ? value
    : parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

export function StaffInboxWorkspace() {
  const [items, setItems] = useState<InboxItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let active = true;
    void fetch("/api/notifications/inbox?limit=50", {
      headers: { Accept: "application/json" },
      cache: "no-store",
      credentials: "same-origin",
    })
      .then(async (response) => {
        if (!active) return;
        if (!response.ok) {
          setError(
            response.status === 401
              ? "Phiên đăng nhập đã hết hạn. Đăng nhập lại để xem hộp thư."
              : response.status === 403
                ? "Tài khoản chưa được cấp quyền truy cập thông báo (403)."
                : response.status === 503
                  ? "Notification Service chưa sẵn sàng hoặc chưa cấu hình NOTIFICATION_API_BASE_URL."
                  : "Không thể tải hộp thư thông báo.",
          );
          setLoading(false);
          return;
        }
        const payload = (await response.json()) as unknown;
        if (!active) return;
        setItems(Array.isArray(payload) ? (payload as InboxItem[]) : []);
        setError(null);
        setLoading(false);
        window.dispatchEvent(new Event(STAFF_INBOX_UPDATED_EVENT));
      })
      .catch(() => {
        if (active) {
          setError("Tạm thời không kết nối được Notification Service.");
          setLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, [attempt]);

  async function handleMarkRead(notificationId: string) {
    setBusyId(notificationId);
    setError(null);
    try {
      const response = await fetch(`/api/notifications/inbox/${encodeURIComponent(notificationId)}/read`, {
        method: "POST",
        headers: { Accept: "application/json" },
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setError("Không thể đánh dấu thông báo đã đọc.");
        return;
      }
      const updated = (await response.json()) as InboxItem;
      setItems((current) =>
        current.map((item) => (item.notificationId === notificationId ? updated : item)),
      );
      window.dispatchEvent(new Event(STAFF_INBOX_UPDATED_EVENT));
    } catch {
      setError("Tạm thời không kết nối được Notification Service.");
    } finally {
      setBusyId(null);
    }
  }

  const unreadCount = items.filter((item) => item.readAt === null).length;

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="staff-inbox-title">
        <div className="panel-heading">
          <div>
            <h2 id="staff-inbox-title">Hộp thư cá nhân</h2>
            <span className="muted-note">{`${unreadCount} chưa đọc / ${items.length} thông báo`}</span>
          </div>
          <button
            className="bank-button secondary"
            type="button"
            disabled={loading}
            onClick={() => {
              setLoading(true);
              setError(null);
              setAttempt((value) => value + 1);
            }}
          >
            Tải lại
          </button>
        </div>

        {error ? (
          <div className="state-box" role="alert">
            <p className="field-error" style={{ margin: 0 }}>{error}</p>
          </div>
        ) : null}

        {loading ? (
          <div className="state-box" role="status">Đang tải thông báo…</div>
        ) : items.length === 0 ? (
          <div className="state-box">Chưa có thông báo nội bộ nào cho tài khoản của bạn.</div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Trạng thái</th>
                  <th>Mẫu / Tài nguyên</th>
                  <th>Mã sự cố</th>
                  <th>Resource ID</th>
                  <th>Thời gian</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {items.map((item) => (
                  <tr key={item.notificationId}>
                    <td>
                      <StatusBadge tone={item.readAt ? "neutral" : "warning"}>
                        {item.readAt ? "Đã đọc" : "Chưa đọc"}
                      </StatusBadge>
                    </td>
                    <td>
                      <strong>{item.templateCode}</strong>
                      <div className="muted-note">{item.resourceType}</div>
                    </td>
                    <td><code>{item.failureCode}</code></td>
                    <td><code>{item.resourceId.slice(0, 8)}…</code></td>
                    <td>{formatDate(item.createdAt)}</td>
                    <td>
                      {item.readAt ? (
                        <span className="muted-note">{formatDate(item.readAt)}</span>
                      ) : (
                        <button
                          className="link-button"
                          type="button"
                          disabled={busyId === item.notificationId}
                          onClick={() => void handleMarkRead(item.notificationId)}
                        >
                          {busyId === item.notificationId ? "Đang cập nhật…" : "Đánh dấu đã đọc"}
                        </button>
                      )}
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
