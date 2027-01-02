"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { parseNotifications, parseNotification, type NotificationItem } from "@corebank/api-contracts";
import { parseProblem, toastForError } from "@/lib/api-error";
import { toast } from "sonner";
import { NOTIFICATIONS_UPDATED_EVENT } from "./unread-notification-badge";

type State = { status: "loading" } | { status: "ready"; notifications: NotificationItem[] } |
  { status: "unauthorized" | "forbidden" | "unavailable" | "invalid-response" };

function templateHeading(templateCode: string): string {
  switch (templateCode) {
    case "TRANSFER_FAILED":
      return "Chuyển tiền không hoàn tất";
    case "TRANSFER_SETTLED":
    case "P2P_RECEIVED":
      return "Biến động chuyển tiền thành công";
    case "OPS_TEST_EMAIL":
      return "Thông báo kiểm thử vận hành";
    default:
      return templateCode.replaceAll("_", " ");
  }
}

function failureMessage(code: string) {
  if (code === "INSUFFICIENT_FUNDS") return "Ledger từ chối giao dịch do tài khoản nguồn không đủ số dư.";
  if (!code || code === "NONE") return "Thông báo trạng thái từ Notification Service.";
  return "Transfer Service ghi nhận giao dịch không hoàn tất.";
}

export function NotificationInbox({ notificationId }: { notificationId?: string }) {
  const [state, setState] = useState<State>({ status: "loading" });
  const [busyId, setBusyId] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let active = true;
    void fetch("/api/notifications?limit=100", {
      headers: { Accept: "application/json" },
      cache: "no-store",
      credentials: "same-origin",
    }).then(async (response) => {
      if (response.status === 401) return { status: "unauthorized" } as const;
      if (response.status === 403) return { status: "forbidden" } as const;
      if (!response.ok) return { status: "unavailable" } as const;
      const payload: unknown = await response.json();
      const record = typeof payload === "object" && payload !== null
        ? payload as { notifications?: unknown }
        : null;
      const notifications = parseNotifications(record?.notifications);
      return notifications ? { status: "ready", notifications } as const : { status: "invalid-response" } as const;
    }).catch((error: unknown) => {
      if (error instanceof TypeError) return { status: "unavailable" } as const;
      throw error;
    }).then((result) => {
      if (active) {
        if (result.status !== "ready") {
          toastForError(result.status, undefined, {});
        }
        setState(result);
      }
    });
    return () => { active = false; };
  }, [attempt]);

  async function markRead(id: string) {
    setBusyId(id);
    try {
      const response = await fetch(`/api/notifications/${encodeURIComponent(id)}/read`, {
        method: "POST",
        headers: { Accept: "application/json" },
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        const payload: unknown = await response.json().catch(() => null);
        const problem = parseProblem(payload);
        const errorToken = response.status === 401 ? "unauthorized" : response.status === 403 ? "forbidden" : "unavailable";
        toastForError(errorToken, problem, {});
        setState({ status: response.status === 401 ? "unauthorized" : response.status === 403 ? "forbidden" : "unavailable" });
        return;
      }
      const payload: unknown = await response.json();
      const record = typeof payload === "object" && payload !== null
        ? payload as { notification?: unknown }
        : null;
      const notification = parseNotification(record?.notification);
      if (!notification) {
        setState({ status: "invalid-response" });
        return;
      }
      setState((current) => current.status === "ready"
        ? { status: "ready", notifications: current.notifications.map((item) => item.notificationId === id ? notification : item) }
        : current);
      window.dispatchEvent(new Event(NOTIFICATIONS_UPDATED_EVENT));
    } catch (error) {
      if (error instanceof TypeError) {
        toast.error("Không thể đánh dấu đã đọc", { description: "Dịch vụ tạm thời không khả dụng" });
        setState({ status: "unavailable" });
      }
      else throw error;
    } finally {
      setBusyId(null);
    }
  }

  if (state.status === "loading") return <section className="bank-panel state-box" role="status">Đang tải thông báo…</section>;
  if (state.status !== "ready") {
    const copy = state.status === "unauthorized" ? "Phiên đăng nhập đã hết hạn."
      : state.status === "forbidden" ? "Bạn chưa được cấp quyền xem hộp thư."
        : state.status === "invalid-response" ? "Notification Service trả về dữ liệu không hợp lệ."
          : "Không thể tải hộp thư lúc này.";
    return (
      <section className="bank-panel state-box error" role="alert">
        <strong>Hộp thư chưa khả dụng</strong><p>{copy}</p>
        {state.status === "unauthorized" ? <Link className="bank-button secondary" href="/login">Đăng nhập lại</Link> : null}
        {state.status === "forbidden" ? <Link className="bank-button secondary" href="/forbidden">Thông tin quyền truy cập</Link> : null}
        <button className="bank-button secondary" type="button" onClick={() => { setState({ status: "loading" }); setAttempt((value) => value + 1); }}>Thử lại</button>
      </section>
    );
  }

  const items = notificationId
    ? state.notifications.filter((item) => item.notificationId === notificationId)
    : state.notifications;
  if (items.length === 0) {
    return (
      <section className="bank-panel state-box">
        <strong>{notificationId ? "Không tìm thấy thông báo" : "Chưa có thông báo"}</strong>
        <p>{notificationId ? "Thông báo không tồn tại trong hộp thư của bạn." : "Thông báo được backend tạo sẽ xuất hiện tại đây."}</p>
        {notificationId ? <Link className="bank-button secondary" href="/notifications">Về hộp thư</Link> : null}
      </section>
    );
  }

  return (
    <section className="bank-panel">
      <div className="panel-heading">
        <div><h2>{notificationId ? "Thông tin thông báo" : "Hộp thư"}</h2><span className="muted-note">{items.filter((item) => item.readAt === null).length} chưa đọc trong mục hiển thị</span></div>
        <button className="bank-button secondary" type="button" onClick={() => { setState({ status: "loading" }); setAttempt((value) => value + 1); }}>Tải lại</button>
      </div>
      <ul className="notification-list">
        {items.map((item) => (
          <li className={item.readAt ? "notification-item" : "notification-item unread"} key={item.notificationId}>
            <div className="inline-actions">
              <span className="eyebrow">TRANSFER · {item.templateCode}</span>
              <span className={`status-badge ${item.readAt ? "" : "status-warning"}`}>{item.readAt ? "Đã đọc" : "Chưa đọc"}</span>
            </div>
            <h2>{templateHeading(item.templateCode)}</h2>
            <p>{failureMessage(item.failureCode)}</p>
            <dl className="notification-details">
              <div><dt>Mã chuyển tiền</dt><dd><code>{item.resourceId}</code></dd></div>
              <div><dt>Mã sự cố</dt><dd><code>{item.failureCode}</code></dd></div>
              <div><dt>Thời gian</dt><dd>{new Intl.DateTimeFormat("vi-VN", { dateStyle: "medium", timeStyle: "short" }).format(new Date(item.createdAt))}</dd></div>
            </dl>
            <div className="inline-actions">
              <Link className="bank-button secondary" href={`/notifications/${item.notificationId}`}>Chi tiết</Link>
              {!item.readAt ? (
                <button className="bank-button" disabled={busyId === item.notificationId} type="button" onClick={() => void markRead(item.notificationId)}>
                  {busyId === item.notificationId ? "Đang cập nhật…" : "Đánh dấu đã đọc"}
                </button>
              ) : null}
            </div>
          </li>
        ))}
      </ul>
      {notificationId ? <div className="panel-heading"><Link className="bank-button secondary" href="/notifications">Về hộp thư</Link></div> : null}
    </section>
  );
}
