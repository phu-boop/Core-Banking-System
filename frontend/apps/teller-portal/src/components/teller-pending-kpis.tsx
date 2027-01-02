"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";

type Metric = {
  label: string;
  href: string;
  value: string;
  tone: "neutral" | "success" | "warning";
};

export function TellerPendingKpis() {
  const [metrics, setMetrics] = useState<Metric[]>([
    { label: "Yêu cầu user chờ duyệt", href: "/user-provisioning", value: "…", tone: "neutral" },
    { label: "Yêu cầu mở TK chờ duyệt", href: "/accounts/open", value: "…", tone: "neutral" },
    { label: "Yêu cầu vòng đời TK", href: "/accounts/lifecycle", value: "…", tone: "neutral" },
    { label: "Trạng thái quỹ tiền mặt", href: "/cash/drawer", value: "…", tone: "neutral" },
  ]);

  useEffect(() => {
    let active = true;
    const countOf = async (url: string) => {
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
    };
    const drawerStatus = async () => {
      try {
        const res = await fetch("/api/cash/drawer", { credentials: "same-origin", cache: "no-store" });
        if (!res.ok) return null;
        const data = (await res.json()) as { drawer?: { status?: string } | null };
        return data.drawer?.status ?? "CHƯA MỞ";
      } catch {
        return null;
      }
    };

    void Promise.all([
      countOf("/api/user-provisioning/requests?page=0&size=1&status=PENDING_APPROVAL"),
      countOf("/api/account-opening/requests?page=0&size=1&status=PENDING_APPROVAL"),
      countOf("/api/account-lifecycle/requests?page=0&size=1&status=PENDING_APPROVAL"),
      drawerStatus(),
    ]).then(([users, opening, lifecycle, drawer]) => {
      if (!active) return;
      setMetrics([
        {
          label: "Yêu cầu user chờ duyệt",
          href: "/user-provisioning",
          value: users === null ? "—" : String(users),
          tone: users === null ? "neutral" : users > 0 ? "warning" : "success",
        },
        {
          label: "Yêu cầu mở TK chờ duyệt",
          href: "/accounts/open",
          value: opening === null ? "—" : String(opening),
          tone: opening === null ? "neutral" : opening > 0 ? "warning" : "success",
        },
        {
          label: "Yêu cầu vòng đời TK",
          href: "/accounts/lifecycle",
          value: lifecycle === null ? "—" : String(lifecycle),
          tone: lifecycle === null ? "neutral" : lifecycle > 0 ? "warning" : "success",
        },
        {
          label: "Trạng thái quỹ tiền mặt",
          href: "/cash/drawer",
          value: drawer ?? "—",
          tone: drawer === "OPEN" ? "success" : "warning",
        },
      ]);
    });
    return () => { active = false; };
  }, []);

  return (
    <section aria-label="Tổng quan quầy giao dịch" style={{ marginBottom: 20 }}>
      <div style={{ display: "grid", gap: 12, gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))" }}>
        {metrics.map((m) => (
          <Link className="workflow-card" href={m.href} key={m.href} style={{ textDecoration: "none" }}>
            <StatusBadge tone={m.tone}>{m.tone === "success" ? "LIVE" : m.tone === "warning" ? "CHÚ Ý" : "N/A"}</StatusBadge>
            <strong style={{ fontSize: "1.35rem", display: "block", marginTop: 6 }}>{m.value}</strong>
            <span>{m.label}</span>
          </Link>
        ))}
      </div>
    </section>
  );
}
