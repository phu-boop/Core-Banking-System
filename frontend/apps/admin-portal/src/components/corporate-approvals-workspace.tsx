"use client";

import { useRef, useState } from "react";
import type { FormEvent } from "react";
import { toast } from "sonner";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  corporateErrorMessage,
  corporateStatusLabel,
  corporateStatusTone,
  isUuid,
  parseApprovalDecision,
  parseApprovalHistoryList,
  parseApprovalPolicy,
  parseApprovalPolicyList,
  parseApprovalRequestList,
  requestCorporateBff,
  validateCorporateDecisionInput,
  validateCreatePolicyInput,
} from "@corebank/api-contracts/corporate-approval";
import type {
  ApprovalDecisionType,
  ApprovalHistoryItem,
  ApprovalPolicy,
  ApprovalRequest,
} from "@corebank/api-contracts/corporate-approval";

type LevelDraft = { roleCode: string; mandateScope: string };

function formatDate(value: string | null): string {
  if (!value) return "—";
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

export function CorporateApprovalsWorkspace() {
  const [orgInput, setOrgInput] = useState("");
  const [activeOrgId, setActiveOrgId] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [policies, setPolicies] = useState<ApprovalPolicy[]>([]);
  const [requests, setRequests] = useState<ApprovalRequest[]>([]);

  const [operationType, setOperationType] = useState("CORPORATE_TRANSFER");
  const [levels, setLevels] = useState<LevelDraft[]>([
    { roleCode: "CFO", mandateScope: "TRANSFER_APPROVE" },
    { roleCode: "CEO", mandateScope: "HIGH_VALUE" },
  ]);
  const [policyBusy, setPolicyBusy] = useState(false);
  const [policyError, setPolicyError] = useState<string | null>(null);

  const [selected, setSelected] = useState<ApprovalRequest | null>(null);
  const [history, setHistory] = useState<ApprovalHistoryItem[] | null>(null);
  const [reason, setReason] = useState("");
  const [busyDecision, setBusyDecision] = useState<ApprovalDecisionType | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const decisionKeyRef = useRef<{ fingerprint: string; key: string } | null>(null);

  async function loadOrganization(orgId: string) {
    if (!isUuid(orgId)) {
      setLoadError("Organization ID phải là UUID hợp lệ.");
      return;
    }
    setLoading(true);
    setLoadError(null);
    setSelected(null);
    setHistory(null);
    try {
      const [policyRes, reqRes] = await Promise.all([
        requestCorporateBff(`/api/corporate/organizations/${orgId}/policies`),
        requestCorporateBff(`/api/corporate/organizations/${orgId}/approvals`),
      ]);
      if (!policyRes.ok && !reqRes.ok) {
        setLoadError(corporateErrorMessage(reqRes.problem?.code, reqRes.error));
        return;
      }
      setActiveOrgId(orgId);
      setPolicies(policyRes.ok ? (parseApprovalPolicyList(policyRes.payload) ?? []) : []);
      setRequests(reqRes.ok ? (parseApprovalRequestList(reqRes.payload) ?? []) : []);
      if (!policyRes.ok) {
        toast.warning(`Chưa tải được policy: ${corporateErrorMessage(policyRes.problem?.code, policyRes.error)}`);
      }
    } finally {
      setLoading(false);
    }
  }

  async function handleCreatePolicy(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!activeOrgId || policyBusy) return;
    const validated = validateCreatePolicyInput({ operationType, levels });
    if (!validated) {
      setPolicyError("Vui lòng kiểm tra operationType (không dấu cách) và các mã roleCode/mandateScope (A–Z, 0–9, _).");
      return;
    }
    setPolicyError(null);
    setPolicyBusy(true);
    try {
      const res = await requestCorporateBff(`/api/corporate/organizations/${activeOrgId}/policies`, {
        method: "POST",
        body: validated,
      });
      if (!res.ok) {
        setPolicyError(corporateErrorMessage(res.problem?.code, res.error));
        return;
      }
      if (!parseApprovalPolicy(res.payload)) {
        setPolicyError("Phản hồi tạo policy không hợp lệ.");
        return;
      }
      toast.success("Đã tạo draft approval policy.");
      await loadOrganization(activeOrgId);
    } finally {
      setPolicyBusy(false);
    }
  }

  async function handleActivatePolicy(policyId: string) {
    if (!activeOrgId) return;
    const res = await requestCorporateBff(
      `/api/corporate/organizations/${activeOrgId}/policies/${policyId}/activate`,
      { method: "POST" },
    );
    if (!res.ok) {
      toast.error(corporateErrorMessage(res.problem?.code, res.error));
      return;
    }
    toast.success("Đã kích hoạt policy version.");
    await loadOrganization(activeOrgId);
  }

  async function openRequest(item: ApprovalRequest) {
    if (!activeOrgId) return;
    setSelected(item);
    setReason("");
    setActionError(null);
    setHistory(null);
    const res = await requestCorporateBff(
      `/api/corporate/organizations/${activeOrgId}/approvals/${item.approvalId}/history`,
    );
    if (res.ok) {
      setHistory(parseApprovalHistoryList(res.payload) ?? []);
    }
  }

  async function decide(decision: ApprovalDecisionType) {
    if (!activeOrgId || !selected || busyDecision) return;
    const validated = validateCorporateDecisionInput({
      decision,
      reason: reason.trim() || undefined,
    });
    if (!validated) {
      setActionError("Vui lòng nhập lý do khi từ chối.");
      return;
    }
    const fingerprint = JSON.stringify({ approvalId: selected.approvalId, ...validated });
    if (!decisionKeyRef.current || decisionKeyRef.current.fingerprint !== fingerprint) {
      decisionKeyRef.current = { fingerprint, key: crypto.randomUUID() };
    }
    setBusyDecision(decision);
    setActionError(null);
    try {
      const res = await requestCorporateBff(
        `/api/corporate/organizations/${activeOrgId}/approvals/${selected.approvalId}/decisions`,
        {
          method: "POST",
          body: validated,
          idempotencyKey: decisionKeyRef.current.key,
        },
      );
      if (!res.ok) {
        setActionError(corporateErrorMessage(res.problem?.code, res.error));
        return;
      }
      const parsed = parseApprovalDecision(res.payload);
      if (!parsed) {
        setActionError("Phản hồi phê duyệt không hợp lệ.");
        return;
      }
      toast.success(`Đã ghi nhận quyết định. Trạng thái: ${corporateStatusLabel(parsed.status)}.`);
      decisionKeyRef.current = null;
      await loadOrganization(activeOrgId);
    } finally {
      setBusyDecision(null);
    }
  }

  return (
    <div className="panel-stack">
      <section className="content-panel" aria-labelledby="corp-org-title">
        <div className="section-heading">
          <div>
            <h2 id="corp-org-title">Chọn tổ chức (Organization ID)</h2>
            <p className="muted-note">
              Backend xác minh quyền theo tổ chức (`approval-policy:manage`, Membership &amp; Mandate ACTIVE).
            </p>
          </div>
        </div>
        <form
          className="form-actions"
          onSubmit={(e) => {
            e.preventDefault();
            void loadOrganization(orgInput.trim());
          }}
        >
          <input
            aria-label="Organization ID"
            onChange={(e) => setOrgInput(e.target.value)}
            placeholder="UUID tổ chức..."
            style={{ flex: "1 1 320px" }}
            value={orgInput}
          />
          <button className="bank-button" disabled={loading} type="submit">
            {loading ? "Đang tải…" : "Tải dữ liệu tổ chức"}
          </button>
        </form>
        {loadError ? <p className="field-error" role="alert">{loadError}</p> : null}
      </section>

      {activeOrgId ? (
        <>
          <section className="content-panel" aria-labelledby="corp-policies-title">
            <div className="section-heading">
              <div>
                <h2 id="corp-policies-title">Approval Policies</h2>
                <p className="muted-note">Chỉ một version ACTIVE cho mỗi loại nghiệp vụ; version cũ bất biến.</p>
              </div>
            </div>

            {policies.length === 0 ? (
              <p className="muted-note">Chưa có policy nào cho tổ chức này.</p>
            ) : (
              <div className="table-wrap">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Nghiệp vụ</th>
                      <th>Version</th>
                      <th>Các cấp duyệt</th>
                      <th>Trạng thái</th>
                      <th>Kích hoạt lúc</th>
                      <th>Thao tác</th>
                    </tr>
                  </thead>
                  <tbody>
                    {policies.map((p) => (
                      <tr key={p.policyId}>
                        <td><code>{p.operationType}</code></td>
                        <td>v{p.version}</td>
                        <td>
                          {p.levels.map((l) => `#${l.stepNumber} ${l.roleCode}/${l.mandateScope}`).join(" → ")}
                        </td>
                        <td>
                          <StatusBadge tone={corporateStatusTone(p.status)}>
                            {corporateStatusLabel(p.status)}
                          </StatusBadge>
                        </td>
                        <td>{formatDate(p.activatedAt)}</td>
                        <td>
                          {p.status === "DRAFT" ? (
                            <button
                              className="bank-button secondary"
                              onClick={() => void handleActivatePolicy(p.policyId)}
                              type="button"
                            >
                              Kích hoạt
                            </button>
                          ) : "—"}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}

            <form className="bank-form" onSubmit={(e) => void handleCreatePolicy(e)} style={{ marginTop: 16 }}>
              <label>
                Operation Type
                <input
                  onChange={(e) => setOperationType(e.target.value)}
                  value={operationType}
                />
              </label>
              <div style={{ display: "grid", gap: 8 }}>
                <strong>Các cấp duyệt tuần tự</strong>
                {levels.map((lvl, idx) => (
                  <div key={idx} style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                    <input
                      aria-label={`Role cấp ${idx + 1}`}
                      onChange={(e) =>
                        setLevels((prev) =>
                          prev.map((item, i) => (i === idx ? { ...item, roleCode: e.target.value } : item)),
                        )
                      }
                      placeholder="Role code (vd CFO)"
                      value={lvl.roleCode}
                    />
                    <input
                      aria-label={`Mandate cấp ${idx + 1}`}
                      onChange={(e) =>
                        setLevels((prev) =>
                          prev.map((item, i) => (i === idx ? { ...item, mandateScope: e.target.value } : item)),
                        )
                      }
                      placeholder="Mandate scope"
                      value={lvl.mandateScope}
                    />
                    {levels.length > 1 ? (
                      <button
                        className="bank-button secondary"
                        onClick={() => setLevels((prev) => prev.filter((_, i) => i !== idx))}
                        type="button"
                      >
                        Xóa
                      </button>
                    ) : null}
                  </div>
                ))}
                <div className="form-actions">
                  <button
                    className="bank-button secondary"
                    onClick={() => setLevels((prev) => [...prev, { roleCode: "", mandateScope: "" }])}
                    type="button"
                  >
                    + Thêm cấp duyệt
                  </button>
                  <button className="bank-button" disabled={policyBusy} type="submit">
                    {policyBusy ? "Đang tạo…" : "Tạo draft policy"}
                  </button>
                </div>
              </div>
              {policyError ? <p className="field-error" role="alert">{policyError}</p> : null}
            </form>
          </section>

          <section className="content-panel" aria-labelledby="corp-requests-title">
            <div className="section-heading">
              <div>
                <h2 id="corp-requests-title">Yêu cầu phê duyệt doanh nghiệp</h2>
                <p className="muted-note">Duyệt tuần tự theo từng cấp; giữ nguyên policy version tại thời điểm tạo.</p>
              </div>
            </div>

            {requests.length === 0 ? (
              <p className="muted-note">Chưa có yêu cầu phê duyệt nào.</p>
            ) : (
              <div className="table-wrap">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Approval ID</th>
                      <th>Nghiệp vụ</th>
                      <th>Reference</th>
                      <th>Policy</th>
                      <th>Cấp hiện tại</th>
                      <th>Trạng thái</th>
                      <th>Thao tác</th>
                    </tr>
                  </thead>
                  <tbody>
                    {requests.map((r) => (
                      <tr key={r.approvalId}>
                        <td><code>{r.approvalId.slice(0, 8)}…</code></td>
                        <td><code>{r.operationType}</code></td>
                        <td><code>{r.operationReference}</code></td>
                        <td>v{r.policyVersion}</td>
                        <td>{r.currentStep ?? "—"}</td>
                        <td>
                          <StatusBadge tone={corporateStatusTone(r.status)}>
                            {corporateStatusLabel(r.status)}
                          </StatusBadge>
                        </td>
                        <td>
                          <button
                            className="bank-button secondary"
                            onClick={() => void openRequest(r)}
                            type="button"
                          >
                            Xem &amp; Lịch sử
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          {selected ? (
            <section className="content-panel" aria-labelledby="corp-decision-title">
              <div className="section-heading">
                <div>
                  <h2 id="corp-decision-title">Chi tiết {selected.approvalId}</h2>
                  <p className="muted-note">
                    {selected.operationType} · Ref: <code>{selected.operationReference}</code> · Policy v
                    {selected.policyVersion} · Bước hiện tại: {selected.currentStep ?? "Hoàn tất"}
                  </p>
                </div>
              </div>

              {selected.status === "PENDING" ? (
                <div className="bank-form">
                  <label>
                    Lý do / ghi chú (bắt buộc khi từ chối)
                    <textarea
                      maxLength={1024}
                      onChange={(e) => setReason(e.target.value)}
                      value={reason}
                    />
                  </label>
                  {actionError ? <p className="field-error" role="alert">{actionError}</p> : null}
                  <div className="form-actions">
                    <button
                      className="bank-button"
                      disabled={busyDecision !== null}
                      onClick={() => void decide("APPROVE")}
                      type="button"
                    >
                      {busyDecision === "APPROVE" ? "Đang duyệt…" : "APPROVE cấp hiện tại"}
                    </button>
                    <button
                      className="bank-button secondary"
                      disabled={busyDecision !== null}
                      onClick={() => void decide("REJECT")}
                      type="button"
                    >
                      {busyDecision === "REJECT" ? "Đang từ chối…" : "REJECT"}
                    </button>
                  </div>
                </div>
              ) : null}

              <div style={{ marginTop: 16 }}>
                <h3>Lịch sử phê duyệt (append-only)</h3>
                {history === null ? (
                  <p className="muted-note">Đang tải lịch sử…</p>
                ) : history.length === 0 ? (
                  <p className="muted-note">Chưa có quyết định nào.</p>
                ) : (
                  <div className="table-wrap">
                    <table className="data-table">
                      <thead>
                        <tr>
                          <th>Cấp</th>
                          <th>Quyết định</th>
                          <th>Lý do</th>
                          <th>Policy</th>
                          <th>Thời gian</th>
                        </tr>
                      </thead>
                      <tbody>
                        {history.map((h) => (
                          <tr key={h.historyId}>
                            <td>#{h.stepNumber}</td>
                            <td>{h.decision}</td>
                            <td>{h.reason ?? "—"}</td>
                            <td>v{h.policyVersion}</td>
                            <td>{formatDate(h.occurredAt)}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </section>
          ) : null}
        </>
      ) : null}
    </div>
  );
}
