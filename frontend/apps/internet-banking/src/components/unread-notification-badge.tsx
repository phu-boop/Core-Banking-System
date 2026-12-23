"use client";

import { useEffect, useState } from "react";
import { countUnread, parseNotifications } from "@corebank/api-contracts";

export function UnreadNotificationBadge() {
  const [unread, setUnread] = useState<number | null>(null);

  useEffect(() => {
    let active = true;
    void fetch("/api/notifications?limit=100", {
      headers: { Accept: "application/json" },
      credentials: "same-origin",
      cache: "no-store",
    }).then(async (response) => {
      if (!response.ok) return null;
      const payload: unknown = await response.json();
      const record = typeof payload === "object" && payload !== null
        ? payload as { notifications?: unknown }
        : null;
      return parseNotifications(record?.notifications);
    }).then((notifications) => {
      if (active && notifications) setUnread(countUnread(notifications));
    }).catch((error: unknown) => {
      if (!(error instanceof TypeError)) throw error;
    });
    return () => {
      active = false;
    };
  }, []);

  if (unread === null || unread === 0) return null;
  return <span className="unread-count" aria-label={`${unread} thông báo chưa đọc`}>{unread > 99 ? "99+" : unread}</span>;
}
