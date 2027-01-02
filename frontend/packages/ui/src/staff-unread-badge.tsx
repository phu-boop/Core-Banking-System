"use client";

import { useEffect, useState } from "react";

export const STAFF_INBOX_UPDATED_EVENT = "corebank:staff-inbox-updated";

export function StaffUnreadBadge() {
  const [unread, setUnread] = useState<number | null>(null);

  useEffect(() => {
    let active = true;
    const load = () => {
      void fetch("/api/notifications/inbox?limit=50", {
        headers: { Accept: "application/json" },
        credentials: "same-origin",
        cache: "no-store",
      })
        .then(async (response) => {
          if (!response.ok) return null;
          const payload = (await response.json()) as unknown;
          if (!Array.isArray(payload)) return null;
          return payload.filter(
            (item): item is { readAt?: string | null } =>
              typeof item === "object" && item !== null && (item as { readAt?: unknown }).readAt === null,
          ).length;
        })
        .then((count) => {
          if (active && typeof count === "number") setUnread(count);
        })
        .catch(() => {
          // Non-blocking nav indicator; inbox page surfaces full error details.
        });
    };

    load();
    window.addEventListener(STAFF_INBOX_UPDATED_EVENT, load);
    return () => {
      active = false;
      window.removeEventListener(STAFF_INBOX_UPDATED_EVENT, load);
    };
  }, []);

  if (unread === null || unread === 0) return null;
  return (
    <span className="staff-unread-badge" aria-label={`${unread} thông báo chưa đọc`}>
      {unread > 99 ? "99+" : unread}
    </span>
  );
}
