"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";

type PendingMetric = {
  label: string;
  href: string;
  count: number | null;
  error?: boolean;
};

async function fetchTotal(url: string): Promise<number | null> {
  try {
    const res = await fetch(url, { credentials: "same-origin", cache: "no-store" });
    if (!res.ok) return null;
    const data = (await res.json()) as { total?: unknown; totalElements?: unknown; items?: unknown[] };
    if (typeof data.total === "number") return data.total;
    if (typeof data.totalElements === "number") return data.totalElements;
    if (Array.isArray(data.items)) return data.items.length;
    return null;
  } catch {
    return null;
  }
}

export function AdminPendingKpis() {
  const [metrics, setMetrics] = useState<PendingMetric[]>([
    { label: "Duyệt tạo user", href: "/user-provisioning", count: null },
    { label: "Duyệt mở tài khoản", href: "/accounts/approvals", count: null },
    { label: "Duyệt vòng đời TK", href: "/accounts/lifecycle-approvals", count: null },
    { label: "Duyệt rút tiền ≥ 50M", href: "/cash/approvals", count: null },
  ]);

  useEffect(() => {
    let active = true;
    void Promise.all([
      fetchTotal("/api/user-provisioning/requests?page=0&size=1&status=PENDING_APPROVAL"),
      fetchTotal("/api/account-opening/requests?page=0&size=1&status=PENDING_APPROVAL"),
      fetchTotal("/api/account-lifecycle/requests?page=0&size=1&status=PENDING_APPROVAL"),
      fetchTotal("/api/cash/transactions?page=0&size=1&status=PENDING_APPROVAL"),
    ]).then(([users, opening, lifecycle, cash]) => {
      if (!active) return;
      setMetrics([
        { label: "Duyệt tạo user", href: "/user-provisioning", count: users, error: users === null },
        { label: "Duyệt mở tài khoản", href: "/accounts/approvals", count: opening, error: opening === null },
        { label: "Duyệt vòng đời TK", href: "/accounts/lifecycle-approvals", count: lifecycle, error: lifecycle === null },
        { label: "Duyệt rút tiền ≥ 50M", href: "/cash/approvals", count: cash, error: cash === null },
      ]);
    });
    return () => { active = false; };
  }, []);

  return (
    <section aria-label="Hàng đợi phê duyệt" style={{ marginBottom: 20 }}>
      <div style={{ display: "grid", gap: 12, gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))" }}>
        {metrics.map((m) => (
          <Link className="capability-card" href={m.href} key={m.href} style={{ textDecoration: "none" }}>
            <StatusBadge tone={m.error ? "neutral" : (m.count ?? 0) > 0 ? "warning" : "success"}>
              {m.error ? "N/A" : m.count === null ? "…" : `${m.count} CHỜ DUYỆT`}
            </StatusBadge>
            <strong style={{ fontSize: "1.45rem", display: "block", marginTop: 6 }}>
              {m.error ? "—" : m.count === null ? "…" : m.count}
            </strong>
            <span>{m.label}</span>
          </Link>
        ))}
      </div>
    </section>
  );
}
