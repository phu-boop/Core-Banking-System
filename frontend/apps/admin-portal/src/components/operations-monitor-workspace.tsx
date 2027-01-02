"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";

type ServiceStatus = "UP" | "DOWN" | "UNAVAILABLE" | "UNCONFIGURED";

type ServiceHealthItem = {
  id: string;
  label: string;
  domain: string;
  status: ServiceStatus;
  httpStatus: number | null;
  latencyMs: number | null;
};

type HealthSnapshot = {
  checkedAt: string;
  summary: {
    total: number;
    up: number;
    down: number;
    unavailable: number;
    unconfigured: number;
  };
  services: ServiceHealthItem[];
};

type OutboxItem = {
  notificationId?: string;
  eventId?: string;
  notificationKey?: string;
  eventType?: string;
  status: string;
  attemptCount?: number;
  lastError?: string | null;
  errorCode?: string | null;
  createdAt?: string;
  updatedAt?: string;
};

type OutboxGroup = {
  service: "notification" | "transfer";
  items: OutboxItem[];
  total: number;
  error?: string;
};

function statusTone(status: ServiceStatus): "success" | "danger" | "warning" | "neutral" {
  switch (status) {
    case "UP":
      return "success";
    case "DOWN":
      return "danger";
    case "UNAVAILABLE":
      return "warning";
    default:
      return "neutral";
  }
}

function statusLabel(status: ServiceStatus): string {
  switch (status) {
    case "UP":
      return "Hoạt động";
    case "DOWN":
      return "Sự cố (DOWN)";
    case "UNAVAILABLE":
      return "Không kết nối";
    default:
      return "Chưa cấu hình";
  }
}

function formatTime(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "medium" });
}

export function OperationsMonitorWorkspace() {
  const [snapshot, setSnapshot] = useState<HealthSnapshot | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [refreshKey, setRefreshKey] = useState(0);
  const [loading, setLoading] = useState(true);
  const [autoSeconds, setAutoSeconds] = useState<0 | 15 | 30>(0);
  const [outboxGroups, setOutboxGroups] = useState<OutboxGroup[]>([]);
  const [outboxError, setOutboxError] = useState<string | null>(null);
  const [outboxBusy, setOutboxBusy] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    void fetch("/api/operations/health", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active) return;
        if (!response.ok) {
          setError(
            response.status === 401
              ? "Phiên đăng nhập hết hạn (401). Vui lòng đăng nhập lại."
              : "Không thể lấy dữ liệu sức khỏe hệ thống lúc này.",
          );
          setLoading(false);
          return;
        }
        const data = (await response.json()) as HealthSnapshot;
        if (!active) return;
        setSnapshot(data);
        setError(null);
        setLoading(false);
      })
      .catch(() => {
        if (!active) return;
        setError("Không thể kết nối tới BFF giám sát vận hành.");
        setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [refreshKey]);

  useEffect(() => {
    if (autoSeconds === 0) return;
    const id = window.setInterval(() => {
      setLoading(true);
      setRefreshKey((value) => value + 1);
    }, autoSeconds * 1000);
    return () => window.clearInterval(id);
  }, [autoSeconds]);

  useEffect(() => {
    let active = true;
    void fetch("/api/operations/outbox?size=50", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!response.ok) throw new Error("outbox_unavailable");
        const payload = await response.json() as { groups?: OutboxGroup[] };
        if (active) {
          setOutboxGroups(Array.isArray(payload.groups) ? payload.groups : []);
          setOutboxError(null);
        }
      })
      .catch(() => {
        if (active) setOutboxError("Không thể tải backlog outbox.");
      });
    return () => { active = false; };
  }, [refreshKey]);

  async function replayOutbox(service: "notification" | "transfer", eventId: string) {
    if (outboxBusy) return;
    setOutboxBusy(eventId);
    setOutboxError(null);
    try {
      const response = await fetch("/api/operations/outbox", {
        method: "POST",
        credentials: "same-origin",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ service, eventId }),
      });
      if (!response.ok) {
        setOutboxError(
          response.status === 409
            ? "Outbox event đã hoàn tất hoặc đang ở trạng thái không thể replay."
            : "Không thể replay outbox event.",
        );
        return;
      }
      setRefreshKey((value) => value + 1);
    } finally {
      setOutboxBusy(null);
    }
  }

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="ops-summary-title">
        <div className="panel-heading">
          <div>
            <h2 id="ops-summary-title">Tình trạng 13 Microservices</h2>
            {snapshot ? (
              <p className="muted-note">Cập nhật lần cuối: {formatTime(snapshot.checkedAt)}</p>
            ) : null}
          </div>
          <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
            <label style={{ display: "flex", gap: 6, alignItems: "center", fontSize: 13 }}>
              Tự động:
              <select
                value={autoSeconds}
                onChange={(event) => setAutoSeconds(Number(event.target.value) as 0 | 15 | 30)}
              >
                <option value={0}>Tắt</option>
                <option value={15}>15 giây</option>
                <option value={30}>30 giây</option>
              </select>
            </label>
            <button
              className="bank-button"
              disabled={loading}
              onClick={() => {
                setLoading(true);
                setRefreshKey((value) => value + 1);
              }}
              type="button"
            >
              {loading ? "Đang kiểm tra…" : "Kiểm tra ngay"}
            </button>
          </div>
        </div>

        <p className="panel-note">
          Kiểm tra health và outbox được thực hiện <strong>server-side</strong> qua BFF (không lộ URL nội bộ hay actuator details
          ra trình duyệt). Replay chỉ cho phép chuyển dòng đang pending/in-flight sang retry có kiểm soát.
        </p>

        {error ? (
          <div className="state-box" role="alert">
            <p className="field-error" style={{ margin: 0 }}>{error}</p>
          </div>
        ) : null}

        {snapshot ? (
          <div className="form-grid" style={{ padding: "0 22px 18px" }}>
            <div className="state-box">
              <p className="muted-note">Tổng service</p>
              <strong style={{ fontSize: 24 }}>{snapshot.summary.total}</strong>
            </div>
            <div className="state-box">
              <p className="muted-note">Đang hoạt động (UP)</p>
              <strong style={{ fontSize: 24 }}>{snapshot.summary.up}</strong>
            </div>
            <div className="state-box">
              <p className="muted-note">Sự cố / Mất kết nối</p>
              <strong style={{ fontSize: 24 }}>
                {snapshot.summary.down + snapshot.summary.unavailable}
              </strong>
            </div>
            <div className="state-box">
              <p className="muted-note">Chưa cấu hình URL</p>
              <strong style={{ fontSize: 24 }}>{snapshot.summary.unconfigured}</strong>
            </div>
          </div>
        ) : loading ? (
          <div className="state-box" role="status">Đang kiểm tra trạng thái các microservices…</div>
        ) : null}
      </section>

      <section className="bank-panel" aria-labelledby="outbox-title">
        <div className="panel-heading">
          <h2 id="outbox-title">Outbox backlog & retry</h2>
          <StatusBadge tone="warning">PHASE 8</StatusBadge>
        </div>
        {outboxError ? (
          <div className="state-box" role="alert">
            <p className="field-error" style={{ margin: 0 }}>{outboxError}</p>
          </div>
        ) : null}
        {outboxGroups.length === 0 ? (
          <div className="state-box">Đang tải backlog outbox…</div>
        ) : (
          outboxGroups.map((group) => (
            <div key={group.service} style={{ padding: "0 22px 18px" }}>
              <div className="panel-heading" style={{ paddingInline: 0 }}>
                <h3>{group.service === "notification" ? "Notification Outbox" : "Transfer Event Outbox"}</h3>
                <StatusBadge tone="neutral">{`${group.total} RECORDS`}</StatusBadge>
              </div>
              {group.error ? (
                <div className="state-box"><p className="muted-note" style={{ margin: 0 }}>{group.error}</p></div>
              ) : group.items.length === 0 ? (
                <div className="state-box">Không có outbox event đang chờ.</div>
              ) : (
                <div className="data-table-scroll">
                  <table className="data-table">
                    <thead>
                      <tr>
                        <th>Event ID</th>
                        <th>Loại</th>
                        <th>Trạng thái</th>
                        <th>Lần thử</th>
                        <th>Lỗi</th>
                        <th>Thao tác</th>
                      </tr>
                    </thead>
                    <tbody>
                      {group.items.map((item) => {
                        const eventId = item.eventId ?? item.notificationId ?? "";
                        const type = item.eventType ?? item.notificationKey ?? "—";
                        return (
                          <tr key={eventId}>
                            <td><code>{eventId.slice(0, 8)}…</code></td>
                            <td>{type}</td>
                            <td><StatusBadge tone={item.status === "PUBLISHED" || item.status === "COMPLETED" ? "success" : item.status === "IN_FLIGHT" || item.status === "IN_PROGRESS" ? "warning" : "neutral"}>{item.status}</StatusBadge></td>
                            <td>{item.attemptCount ?? "—"}</td>
                            <td><code>{item.lastError ?? item.errorCode ?? "—"}</code></td>
                            <td>
                              <button
                                className="link-button"
                                type="button"
                                disabled={!eventId || outboxBusy === eventId}
                                onClick={() => void replayOutbox(group.service, eventId)}
                              >
                                Replay
                              </button>
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          ))
        )}
      </section>

      {snapshot ? (
        <section className="bank-panel" aria-labelledby="ops-table-title">
          <div className="panel-heading">
            <h2 id="ops-table-title">Chi tiết từng service</h2>
            <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
              <Link className="bank-button secondary" href="/payments">Đối soát payment</Link>
              <Link className="bank-button secondary" href="/reports">Báo cáo vận hành</Link>
              <Link className="bank-button secondary" href="/audit">Tra cứu Audit</Link>
            </div>
          </div>
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Service</th>
                  <th>Chức năng chính</th>
                  <th>Trạng thái</th>
                  <th>HTTP</th>
                  <th>Độ trễ</th>
                </tr>
              </thead>
              <tbody>
                {snapshot.services.map((service) => (
                  <tr key={service.id}>
                    <td>
                      <strong>{service.label}</strong>
                      <div className="muted-note"><code>{service.id}</code></div>
                    </td>
                    <td>{service.domain}</td>
                    <td>
                      <StatusBadge tone={statusTone(service.status)}>
                        {statusLabel(service.status)}
                      </StatusBadge>
                    </td>
                    <td>{service.httpStatus ?? "—"}</td>
                    <td>{service.latencyMs !== null ? `${service.latencyMs} ms` : "—"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      ) : null}
    </div>
  );
}
