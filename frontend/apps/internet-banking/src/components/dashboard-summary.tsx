"use client";

import { useEffect, useState } from "react";
import { countUnread, parseNotifications, type NotificationItem } from "@corebank/api-contracts";
import Link from "next/link";
import { toastForError } from "@/lib/api-error";

type SummaryState = { status: "loading" } | { status: "ready"; notifications: NotificationItem[] } |
  { status: "unauthorized" | "forbidden" | "unavailable" };

export function DashboardSummary() {
  const [state, setState] = useState<SummaryState>({ status: "loading" });
  useEffect(() => {
    let active = true;
    void fetch("/api/notifications?limit=100", {
      headers: { Accept: "application/json" },
      credentials: "same-origin",
      cache: "no-store",
    }).then(async (response) => {
      if (response.status === 401) return { status: "unauthorized" } as const;
      if (response.status === 403) return { status: "forbidden" } as const;
      if (!response.ok) return { status: "unavailable" } as const;
      const payload: unknown = await response.json();
      const record = typeof payload === "object" && payload !== null
        ? payload as { notifications?: unknown }
        : null;
      const notifications = parseNotifications(record?.notifications);
      return notifications ? { status: "ready", notifications } as const : { status: "unavailable" } as const;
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
    return () => {
      active = false;
    };
  }, []);

  return (
    <div className="summary-grid" aria-label="Tóm tắt">
      <article className="summary-card">
        <span>Thông báo chưa đọc</span>
        <strong>{state.status === "loading" ? "…" : state.status === "ready" ? countUnread(state.notifications) : "—"}</strong>
        <small>{state.status === "ready" ? `Trong ${state.notifications.length} thông báo gần nhất được tải.` : state.status === "unauthorized" ? "Phiên đăng nhập đã hết hạn." : state.status === "forbidden" ? "Không có quyền xem hộp thư." : state.status === "unavailable" ? "Chưa tải được hộp thư." : "Đang tải hộp thư."}</small>
        {state.status === "unauthorized" ? <Link className="link-button" href="/login">Đăng nhập lại</Link> : null}
        {state.status === "forbidden" ? <Link className="link-button" href="/forbidden">Thông tin quyền truy cập</Link> : null}
      </article>
      <article className="summary-card">
        <span>Lịch sử giao dịch</span>
        <strong>Chưa có API</strong>
        <small>Không thay thế bằng dữ liệu Ledger nội bộ.</small>
      </article>
      <article className="summary-card">
        <span>Giao dịch đang xử lý</span>
        <strong>Chưa có API tổng hợp</strong>
        <small>Trạng thái chỉ hiển thị sau khi bạn gửi một giao dịch.</small>
      </article>
    </div>
  );
}
