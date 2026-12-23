"use client";

import { useEffect, useState } from "react";
import {
  countUnreadNotifications,
  formatUnreadNotificationCount,
  NOTIFICATION_INBOX_UPDATED_EVENT,
  requestNotificationProxy,
} from "@/lib/notification-api-core.mjs";

export function NotificationUnreadBadge() {
  const [unreadCount, setUnreadCount] = useState<number | null>(null);

  useEffect(() => {
    let active = true;
    let latestRequest = 0;

    async function refreshCount() {
      const requestNumber = ++latestRequest;
      try {
        const result = await requestNotificationProxy(fetch, { limit: 100 });
        if (!active || requestNumber !== latestRequest) {
          return;
        }
        setUnreadCount(
          result.status === "ok"
            ? countUnreadNotifications(result.notifications)
            : null,
        );
      } catch (error) {
        if (active && requestNumber === latestRequest) {
          console.error("Unable to load notification badge", error);
          setUnreadCount(null);
        }
      }
    }

    function handleVisibilityChange() {
      if (document.visibilityState === "visible") {
        void refreshCount();
      }
    }

    void refreshCount();
    window.addEventListener(NOTIFICATION_INBOX_UPDATED_EVENT, refreshCount);
    document.addEventListener("visibilitychange", handleVisibilityChange);

    return () => {
      active = false;
      window.removeEventListener(NOTIFICATION_INBOX_UPDATED_EVENT, refreshCount);
      document.removeEventListener("visibilitychange", handleVisibilityChange);
    };
  }, []);

  const label = unreadCount === null
    ? null
    : formatUnreadNotificationCount(unreadCount);

  if (label === null) {
    return null;
  }

  return (
    <span
      className="notification-unread-badge"
      aria-label={`${unreadCount} thông báo chưa đọc`}
      aria-live="polite"
    >
      {label}
    </span>
  );
}
