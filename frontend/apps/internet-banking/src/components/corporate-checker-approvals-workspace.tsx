"use client";

import { Fragment, useEffect, useState } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";

type Org = { organizationId: string; name?: string };
type ApprovalRequest = {
  approvalId: string;
  operationType: string;
  operationReference: string;
  status: string;
  currentLevel?: number;
  policyVersion?: number;
  createdAt?: string;
};
type ApprovalHistory = {
  historyId: string;
  stepNumber: number;
  actor: string;
  decision: string;
  reason?: string;
  policyVersion: number;
  occurredAt: string;
  correlationId?: string;
};

export function CorporateCheckerApprovalsWorkspace() {
  const [orgs, setOrgs] = useState<Org[]>([]);
  const [orgId, setOrgId] = useState("");
  const [items, setItems] = useState<ApprovalRequest[]>([]);
  const [comments, setComments] = useState<Record<string, string>>({});
  const [busyId, setBusyId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const [history, setHistory] = useState<Record<string, ApprovalHistory[]>>({});
  const [historyOpen, setHistoryOpen] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    void fetch("/api/corporate/organizations/current", { cache: "no-store" })
      .then(async (res) => {
        if (!active || !res.ok) return;
        const data = (await res.json()) as { items?: Org[] };
        if (active && Array.isArray(data.items) && data.items.length > 0) {
          setOrgs(data.items);
          setOrgId((prev) => prev || data.items![0].organizationId);
        }
      })
      .catch(() => {});
    return () => { active = false; };
  }, []);

  useEffect(() => {
    if (!orgId) return;
    let active = true;
    void fetch(`/api/corporate/organizations/${orgId}/approvals?status=PENDING`, { cache: "no-store" })
      .then(async (res) => {
        if (!active) return;
        if (!res.ok) {
          setError(res.status === 403 ? "Bạn không có quyền xem hàng đợi phê duyệt của tổ chức này (403)." : "Không thể tải danh sách chờ duyệt.");
          setItems([]);
          return;
        }
        const data = (await res.json()) as { items?: ApprovalRequest[] };
        if (active) {
          setError(null);
          setItems(Array.isArray(data.items) ? data.items : []);
        }
      })
      .catch(() => {
        if (active) setError("Tạm thời không kết nối được Corporate Service.");
      });
    return () => { active = false; };
  }, [orgId, tick]);

  async function decide(approvalId: string, decision: "APPROVE" | "REJECT") {
    if (!orgId || busyId) return;
    const comment = (comments[approvalId] ?? "").trim();
    if (decision === "REJECT" && !comment) {
      setError("Vui lòng nhập lý do khi từ chối lệnh doanh nghiệp.");
      return;
    }
    setBusyId(approvalId);
    setError(null);
    setNotice(null);
    try {
      const res = await fetch(`/api/corporate/organizations/${orgId}/approvals/${approvalId}/decisions`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify({ decision, ...(comment ? { comment } : {}) }),
      });
      if (!res.ok) {
        setError(
          res.status === 403
            ? "Bạn thiếu mandate duyệt ở cấp này hoặc vi phạm nguyên tắc maker-checker (403)."
            : res.status === 409
              ? "Yêu cầu đã thay đổi trạng thái (409)."
              : "Không thể ghi nhận quyết định duyệt.",
        );
        return;
      }
      setNotice(`Đã ${decision === "APPROVE" ? "duyệt" : "từ chối"} yêu cầu ${approvalId.slice(0, 8)}….`);
      setTick((v) => v + 1);
    } finally {
      setBusyId(null);
    }
  }

  async function loadHistory(approvalId: string) {
    if (historyOpen === approvalId) {
      setHistoryOpen(null);
      return;
    }
    setHistoryOpen(approvalId);
    if (history[approvalId]) return;
    const res = await fetch(
      `/api/corporate/organizations/${orgId}/approvals/${approvalId}/history`,
      { cache: "no-store" },
    );
    if (!res.ok) {
      setError("Không thể tải lịch sử duyệt yêu cầu.");
      return;
    }
    const data = await res.json() as { items?: ApprovalHistory[] };
    setHistory((prev) => ({ ...prev, [approvalId]: Array.isArray(data.items) ? data.items : [] }));
  }

  return (
    <div className="provisioning-stack">
      <section className="bank-panel">
        <div className="panel-heading">
          <h2>Hàng đợi phê duyệt của tổ chức</h2>
          <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
            {orgs.length > 0 ? (
              <select value={orgId} onChange={(e) => setOrgId(e.target.value)}>
                {orgs.map((o) => (
                  <option key={o.organizationId} value={o.organizationId}>
                    {o.name ?? "Doanh nghiệp"} ({o.organizationId.slice(0, 8)}…)
                  </option>
                ))}
              </select>
            ) : null}
            <button className="bank-button secondary" type="button" onClick={() => setTick((v) => v + 1)}>Tải lại</button>
          </div>
        </div>
        {error ? <div className="state-box" role="alert"><p className="field-error" style={{ margin: 0 }}>{error}</p></div> : null}
        {notice ? <div className="state-box" role="status"><strong>{notice}</strong></div> : null}
        {!orgId ? (
          <div className="state-box">Bạn chưa thuộc tổ chức doanh nghiệp nào.</div>
        ) : items.length === 0 ? (
          <div className="state-box">Không có yêu cầu phê duyệt nào đang chờ xử lý.</div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Approval ID</th>
                  <th>Loại / Tham chiếu</th>
                  <th>Cấp duyệt</th>
                  <th>Trạng thái</th>
                  <th>Ghi chú</th>
                  <th>Quyết định</th>
                </tr>
              </thead>
              <tbody>
                {items.map((item) => (
                  <Fragment key={item.approvalId}>
                  <tr>
                    <td><code>{item.approvalId.slice(0, 8)}…</code></td>
                    <td>{item.operationType} · <code>{item.operationReference}</code></td>
                    <td>{`Cấp ${item.currentLevel ?? 1} (v${item.policyVersion ?? "—"})`}</td>
                    <td><StatusBadge tone="warning">{item.status}</StatusBadge></td>
                    <td>
                      <input
                        placeholder="Lý do (bắt buộc khi từ chối)"
                        value={comments[item.approvalId] ?? ""}
                        onChange={(e) => setComments((prev) => ({ ...prev, [item.approvalId]: e.target.value }))}
                      />
                    </td>
                    <td>
                      <div style={{ display: "flex", gap: 6 }}>
                        <button className="bank-button" disabled={busyId === item.approvalId} type="button" onClick={() => void decide(item.approvalId, "APPROVE")}>Duyệt</button>
                        <button className="bank-button secondary" disabled={busyId === item.approvalId} type="button" onClick={() => void decide(item.approvalId, "REJECT")}>Từ chối</button>
                        <button className="link-button" type="button" onClick={() => void loadHistory(item.approvalId)}>
                          {historyOpen === item.approvalId ? "Ẩn lịch sử" : "Xem lịch sử"}
                        </button>
                      </div>
                    </td>
                  </tr>
                  {historyOpen === item.approvalId ? (
                    <tr key={`${item.approvalId}-history`}>
                      <td colSpan={6}>
                        {!history[item.approvalId] ? (
                          <div className="muted-note">Đang tải lịch sử duyệt…</div>
                        ) : history[item.approvalId].length === 0 ? (
                          <div className="muted-note">Chưa có quyết định nào.</div>
                        ) : (
                          <div style={{ display: "grid", gap: 6 }}>
                            {history[item.approvalId].map((entry) => (
                              <div key={entry.historyId} className="state-box" style={{ margin: 0 }}>
                                <strong>Cấp {entry.stepNumber} · {entry.decision}</strong>
                                <div className="muted-note">
                                  {entry.actor} · {entry.occurredAt ? new Date(entry.occurredAt).toLocaleString("vi-VN") : "—"}
                                </div>
                                {entry.reason ? <p style={{ marginBottom: 0 }}>{entry.reason}</p> : null}
                              </div>
                            ))}
                          </div>
                        )}
                      </td>
                    </tr>
                  ) : null}
                  </Fragment>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
