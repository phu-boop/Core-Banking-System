"use client";

import { useEffect, useState } from "react";
import {
  NOTIFICATION_INBOX_UPDATED_EVENT,
  requestNotificationProxy,
  type NotificationInboxItem,
} from "@/lib/notification-api-core.mjs";

type InboxState =
  | { status: "loading" }
  | { status: "ready"; notifications: NotificationInboxItem[] }
  | {
      status:
        | "unauthorized"
        | "forbidden"
        | "not-found"
        | "configuration-missing"
        | "validation-failed"
        | "unavailable"
        | "invalid-response";
    };

function errorMessage(status: Exclude<InboxState["status"], "loading" | "ready">) {
  switch (status) {
    case "unauthorized":
      return "Phiên đăng nhập hết hạn. Đăng nhập lại để xem thông báo.";
    case "forbidden":
      return "Bạn chưa được cấp quyền xem thông báo.";
    case "not-found":
      return "Không tìm thấy thông báo được yêu cầu.";
    case "configuration-missing":
      return "Frontend chưa cấu hình Notification API.";
    case "validation-failed":
      return "Yêu cầu tải thông báo không hợp lệ.";
    case "invalid-response":
      return "Notification Service trả dữ liệu không hợp lệ.";
    case "unavailable":
      return "Không thể tải thông báo lúc này. Hãy thử lại.";
    default: {
      const exhaustiveCheck: never = status;
      throw new Error(`Unsupported notification state: ${exhaustiveCheck}`);
    }
  }
}

function formattedDate(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(new Date(value));
}

export function NotificationInbox() {
  const [state, setState] = useState<InboxState>({ status: "loading" });
  const [loadingId, setLoadingId] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let active = true;
    async function loadNotifications() {
      try {
        const result = await requestNotificationProxy();
        if (!active) {
          return;
        }
        if (result.status === "ok") {
          setState({ status: "ready", notifications: result.notifications });
        } else {
          setState({ status: result.status });
        }
      } catch (error) {
        if (active) {
          console.error("Unable to load notification inbox", error);
          setState({ status: "unavailable" });
        }
      }
    }
    void loadNotifications();
    return () => {
      active = false;
    };
  }, [attempt]);

  async function markRead(notificationId: string) {
    setLoadingId(notificationId);
    try {
      const result = await requestNotificationProxy(fetch, {
        method: "POST",
        notificationId,
      });
      if (result.status === "ok") {
        setState((current) => current.status === "ready" ? {
          status: "ready",
          notifications: current.notifications.map((item) =>
            item.notificationId === notificationId ? result.notification : item,
          ),
        } : current);
        window.dispatchEvent(new Event(NOTIFICATION_INBOX_UPDATED_EVENT));
      } else {
        setState({ status: result.status });
      }
    } catch (error) {
      console.error("Unable to mark notification as read", error);
      setState({ status: "unavailable" });
    } finally {
      setLoadingId(null);
    }
  }

  return (
    <section className="notification-inbox" aria-label="Hộp thư thông báo">
      <div className="notification-inbox-toolbar">
        <p>Thông báo được làm mới khi bạn mở trang hoặc chọn tải lại.</p>
        <button
          className="button button-secondary"
          type="button"
          onClick={() => {
            setState({ status: "loading" });
            setAttempt((value) => value + 1);
          }}
          disabled={state.status === "loading"}
        >
          Tải lại
        </button>
      </div>

      {state.status === "loading" ? (
        <p className="notification-state" role="status">Đang tải thông báo…</p>
      ) : state.status !== "ready" ? (
        <div className="notification-state notification-state-error" role="alert">
          <p>{errorMessage(state.status)}</p>
          <button
            className="button button-secondary"
            type="button"
            onClick={() => {
              setState({ status: "loading" });
              setAttempt((value) => value + 1);
            }}
          >
            Thử lại
          </button>
        </div>
      ) : state.notifications.length === 0 ? (
        <div className="notification-state">
          <strong>Chưa có thông báo</strong>
          <p>Thông báo về các giao dịch không thành công sẽ xuất hiện tại đây.</p>
        </div>
      ) : (
        <ul className="notification-list" aria-live="polite">
          {state.notifications.map((notification) => (
            <li
              className={notification.readAt ? "notification-card" : "notification-card notification-unread"}
              key={notification.notificationId}
            >
              <div className="notification-card-heading">
                <div>
                  <p className="eyebrow">CHUYỂN TIỀN NỘI BỘ</p>
                  <h2>Chuyển tiền không thành công</h2>
                </div>
                {notification.readAt ? (
                  <span className="notification-read-label">Đã đọc</span>
                ) : (
                  <span className="notification-unread-label">Chưa đọc</span>
                )}
              </div>
              <p className="notification-description">
                Giao dịch bị từ chối do tài khoản nguồn không đủ số dư.
              </p>
              <dl className="notification-details">
                <div>
                  <dt>Mã giao dịch</dt>
                  <dd><code>{notification.resourceId}</code></dd>
                </div>
                <div>
                  <dt>Thời gian</dt>
                  <dd>{formattedDate(notification.createdAt)}</dd>
                </div>
              </dl>
              {!notification.readAt ? (
                <div className="notification-actions">
                  <button
                    className="button button-primary"
                    type="button"
                    onClick={() => void markRead(notification.notificationId)}
                    disabled={loadingId === notification.notificationId}
                  >
                    {loadingId === notification.notificationId ? "Đang cập nhật…" : "Đánh dấu đã đọc"}
                  </button>
                </div>
              ) : null}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
