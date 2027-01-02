"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";
import {
  corporateOrgErrorMessage,
  isCorporateOrgUuid,
  parseMandate,
  parseMandateList,
  parseMembership,
  parseMembershipList,
  parseOrganization,
  parseOrganizationList,
  validateCreateMandateInput,
  validateCreateMembershipInput,
  validateCreateOrganizationInput,
} from "@corebank/api-contracts/corporate-org";
import type {
  CorporateMandate,
  CorporateMembership,
  CorporateOrganization,
} from "@corebank/api-contracts/corporate-org";

function formatDate(value: string): string {
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return parsed.toLocaleString("vi-VN", { dateStyle: "short", timeStyle: "short" });
}

async function readError(response: Response): Promise<string> {
  let payload: unknown = null;
  try {
    payload = (await response.json()) as unknown;
  } catch {
    payload = null;
  }
  const error = typeof payload === "object" && payload !== null && "error" in payload
    ? String((payload as { error?: unknown }).error ?? "")
    : undefined;
  const detail = typeof payload === "object" && payload !== null && "problem" in payload
    && typeof (payload as { problem?: { detail?: unknown } }).problem?.detail === "string"
    ? (payload as { problem: { detail: string } }).problem.detail
    : undefined;
  return corporateOrgErrorMessage(response.status, error, detail);
}

export function CorporateOrgWorkspace() {
  const [organizations, setOrganizations] = useState<CorporateOrganization[]>([]);
  const [orgLoading, setOrgLoading] = useState(true);
  const [selectedOrg, setSelectedOrg] = useState<CorporateOrganization | null>(null);

  const [lookupOrgId, setLookupOrgId] = useState("");
  const [newPartyId, setNewPartyId] = useState("");

  const [members, setMembers] = useState<CorporateMembership[]>([]);
  const [mandates, setMandates] = useState<CorporateMandate[]>([]);
  const [detailLoading, setDetailLoading] = useState(false);

  const [memberUserId, setMemberUserId] = useState("");
  const [memberRoleCode, setMemberRoleCode] = useState("CORPORATE_MAKER");

  const [mandateMembershipId, setMandateMembershipId] = useState("");
  const [mandateScope, setMandateScope] = useState("PAYMENT_SUBMIT");

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    void fetch("/api/corporate/organizations", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active) return;
        if (!response.ok) {
          setError(await readError(response));
          setOrgLoading(false);
          return;
        }
        const raw = (await response.json()) as { items?: unknown };
        const parsed = parseOrganizationList(raw.items);
        if (parsed) setOrganizations(parsed);
        setOrgLoading(false);
      })
      .catch(() => {
        if (!active) return;
        setError(corporateOrgErrorMessage(503, "unavailable"));
        setOrgLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  async function loadOrgDetails(orgId: string) {
    setDetailLoading(true);
    setMembers([]);
    setMandates([]);
    try {
      const [membersRes, mandatesRes] = await Promise.all([
        fetch(`/api/corporate/organizations/${orgId}/members`, { credentials: "same-origin", cache: "no-store" }),
        fetch(`/api/corporate/organizations/${orgId}/mandates`, { credentials: "same-origin", cache: "no-store" }),
      ]);
      if (membersRes.ok) {
        const raw = (await membersRes.json()) as { items?: unknown };
        const parsed = parseMembershipList(raw.items);
        if (parsed) {
          setMembers(parsed);
          if (parsed.length > 0) setMandateMembershipId(parsed[0].membershipId);
        }
      }
      if (mandatesRes.ok) {
        const raw = (await mandatesRes.json()) as { items?: unknown };
        const parsed = parseMandateList(raw.items);
        if (parsed) setMandates(parsed);
      }
    } finally {
      setDetailLoading(false);
    }
  }

  async function handleSelectOrg(org: CorporateOrganization) {
    setError(null);
    setNotice(null);
    setSelectedOrg(org);
    setLookupOrgId(org.organizationId);
    await loadOrgDetails(org.organizationId);
  }

  async function handleLookupOrg(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setNotice(null);
    const trimmed = lookupOrgId.trim();
    if (!isCorporateOrgUuid(trimmed)) {
      setError("Organization ID phải là UUID hợp lệ.");
      return;
    }
    setBusy(true);
    try {
      const response = await fetch(`/api/corporate/organizations/${trimmed}`, {
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setError(await readError(response));
        return;
      }
      const parsed = parseOrganization((await response.json()) as unknown);
      if (!parsed) {
        setError(corporateOrgErrorMessage(502, "invalid_response"));
        return;
      }
      await handleSelectOrg(parsed);
    } catch {
      setError(corporateOrgErrorMessage(503, "unavailable"));
    } finally {
      setBusy(false);
    }
  }

  async function handleCreateOrg(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setNotice(null);
    const validated = validateCreateOrganizationInput({ partyId: newPartyId.trim() });
    if (!validated) {
      setError("Party ID phải là UUID hợp lệ.");
      return;
    }
    setBusy(true);
    try {
      const response = await fetch("/api/corporate/organizations", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify(validated),
      });
      if (!response.ok) {
        setError(await readError(response));
        return;
      }
      const created = parseOrganization((await response.json()) as unknown);
      if (!created) {
        setError(corporateOrgErrorMessage(502, "invalid_response"));
        return;
      }
      setOrganizations((current) => [created, ...current.filter((o) => o.organizationId !== created.organizationId)]);
      setNewPartyId("");
      setNotice(`Đã tạo tổ chức doanh nghiệp ${created.organizationId}.`);
      await handleSelectOrg(created);
    } catch {
      setError(corporateOrgErrorMessage(503, "unavailable"));
    } finally {
      setBusy(false);
    }
  }

  async function handleAddMember(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedOrg) return;
    setError(null);
    setNotice(null);
    const validated = validateCreateMembershipInput({
      userId: memberUserId.trim(),
      roleCode: memberRoleCode,
    });
    if (!validated) {
      setError("Kiểm tra User ID (UUID) và mã Role (IN HOA, chữ/số/gạch dưới).");
      return;
    }
    setBusy(true);
    try {
      const response = await fetch(`/api/corporate/organizations/${selectedOrg.organizationId}/members`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify(validated),
      });
      if (!response.ok) {
        setError(await readError(response));
        return;
      }
      const created = parseMembership((await response.json()) as unknown);
      if (!created) {
        setError(corporateOrgErrorMessage(502, "invalid_response"));
        return;
      }
      setMembers((current) => [created, ...current]);
      setMandateMembershipId(created.membershipId);
      setMemberUserId("");
      setNotice(`Đã thêm thành viên ${created.userId} (${created.roleCode}).`);
    } catch {
      setError(corporateOrgErrorMessage(503, "unavailable"));
    } finally {
      setBusy(false);
    }
  }

  async function handleAddMandate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedOrg) return;
    setError(null);
    setNotice(null);
    if (!isCorporateOrgUuid(mandateMembershipId.trim())) {
      setError("Membership ID phải là UUID hợp lệ.");
      return;
    }
    const validated = validateCreateMandateInput({ mandateScope });
    if (!validated) {
      setError("Mã Mandate phải là chữ IN HOA, chữ số hoặc gạch dưới (vd: PAYMENT_SUBMIT).");
      return;
    }
    setBusy(true);
    try {
      const response = await fetch(
        `/api/corporate/organizations/${selectedOrg.organizationId}/members/${mandateMembershipId.trim()}/mandates`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          credentials: "same-origin",
          cache: "no-store",
          body: JSON.stringify(validated),
        },
      );
      if (!response.ok) {
        setError(await readError(response));
        return;
      }
      const created = parseMandate((await response.json()) as unknown);
      if (!created) {
        setError(corporateOrgErrorMessage(502, "invalid_response"));
        return;
      }
      setMandates((current) => [created, ...current]);
      setNotice(`Đã cấp mandate ${created.mandateScope} cho membership ${created.membershipId}.`);
    } catch {
      setError(corporateOrgErrorMessage(503, "unavailable"));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="provisioning-stack">
      {error ? (
        <section className="bank-panel" role="alert">
          <div className="state-box">
            <p className="field-error" style={{ margin: 0 }}>{error}</p>
          </div>
        </section>
      ) : null}
      {notice ? (
        <section className="bank-panel" role="status">
          <div className="state-box">
            <strong>{notice}</strong>
          </div>
        </section>
      ) : null}

      <section className="bank-panel" aria-labelledby="corp-org-list-title">
        <div className="panel-heading">
          <h2 id="corp-org-list-title">Danh sách & tra cứu tổ chức</h2>
          <Link className="bank-button secondary" href="/corporate/approvals">
            Chính sách phê duyệt DN
          </Link>
        </div>

        <form className="bank-form" onSubmit={handleLookupOrg} noValidate>
          <div style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap" }}>
            <input
              aria-label="Organization ID"
              className="bank-input"
              style={{ flex: "1 1 300px" }}
              placeholder="Nhập Organization UUID để tra cứu…"
              value={lookupOrgId}
              onChange={(event) => setLookupOrgId(event.target.value)}
            />
            <button className="bank-button secondary" disabled={busy} type="submit">
              Tra cứu tổ chức
            </button>
          </div>
        </form>

        <form className="bank-form" onSubmit={handleCreateOrg} noValidate>
          <div style={{ display: "flex", gap: "0.75rem", flexWrap: "wrap" }}>
            <input
              aria-label="Party ID tổ chức"
              className="bank-input"
              style={{ flex: "1 1 300px" }}
              placeholder="Nhập Party ID (ORGANIZATION) để tạo tổ chức mới…"
              value={newPartyId}
              onChange={(event) => setNewPartyId(event.target.value)}
            />
            <button className="bank-button" disabled={busy} type="submit">
              Tạo tổ chức
            </button>
          </div>
        </form>

        {orgLoading ? (
          <div className="state-box" role="status">Đang tải tổ chức thuộc quyền của bạn…</div>
        ) : organizations.length === 0 ? (
          <div className="state-box">
            Chưa có tổ chức nào được liên kết với tài khoản hiện tại. Bạn có thể tra cứu theo Organization UUID hoặc tạo mới.
          </div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Organization ID</th>
                  <th>Party ID</th>
                  <th>Trạng thái</th>
                  <th>Cập nhật</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {organizations.map((org) => (
                  <tr key={org.organizationId}>
                    <td><code>{org.organizationId}</code></td>
                    <td><code>{org.partyId}</code></td>
                    <td>
                      <StatusBadge tone={org.status === "ACTIVE" ? "success" : "neutral"}>
                        {org.status}
                      </StatusBadge>
                    </td>
                    <td>{formatDate(org.updatedAt)}</td>
                    <td>
                      <button
                        className="link-button"
                        onClick={() => void handleSelectOrg(org)}
                        type="button"
                      >
                        {selectedOrg?.organizationId === org.organizationId ? "Đang xem" : "Quản lý"}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {selectedOrg ? (
        <>
          <section className="bank-panel" aria-labelledby="corp-members-title">
            <div className="panel-heading">
              <div>
                <h2 id="corp-members-title">Thành viên tổ chức (Members)</h2>
                <p className="muted-note">Organization ID: <code>{selectedOrg.organizationId}</code></p>
              </div>
              <StatusBadge tone="warning">MEMBERSHIP MGMT</StatusBadge>
            </div>

            <form className="bank-form" onSubmit={handleAddMember} noValidate>
              <div className="form-grid">
                <label>
                  User ID (Identity UUID) <span aria-hidden="true">*</span>
                  <input
                    maxLength={36}
                    placeholder="UUID user trong Identity Service"
                    value={memberUserId}
                    onChange={(event) => setMemberUserId(event.target.value)}
                    required
                  />
                </label>
                <label>
                  Role Code <span aria-hidden="true">*</span>
                  <input
                    maxLength={64}
                    placeholder="CORPORATE_MAKER"
                    value={memberRoleCode}
                    onChange={(event) => setMemberRoleCode(event.target.value.toUpperCase())}
                    required
                  />
                </label>
              </div>
              <div className="form-actions">
                <button className="bank-button" disabled={busy} type="submit">
                  Thêm thành viên
                </button>
              </div>
            </form>

            {detailLoading ? (
              <div className="state-box" role="status">Đang tải thành viên…</div>
            ) : members.length === 0 ? (
              <div className="state-box">Chưa có thành viên nào hoặc bạn chưa có quyền liệt kê thành viên của tổ chức này.</div>
            ) : (
              <div className="data-table-scroll">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Membership ID</th>
                      <th>User ID</th>
                      <th>Role Code</th>
                      <th>Trạng thái</th>
                      <th>Tạo lúc</th>
                    </tr>
                  </thead>
                  <tbody>
                    {members.map((member) => (
                      <tr key={member.membershipId}>
                        <td>
                          <button
                            className="link-button"
                            onClick={() => setMandateMembershipId(member.membershipId)}
                            type="button"
                          >
                            <code>{member.membershipId.slice(0, 8)}…</code>
                          </button>
                        </td>
                        <td><code>{member.userId}</code></td>
                        <td><strong>{member.roleCode}</strong></td>
                        <td><StatusBadge tone={member.status === "ACTIVE" ? "success" : "neutral"}>{member.status}</StatusBadge></td>
                        <td>{formatDate(member.createdAt)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          <section className="bank-panel" aria-labelledby="corp-mandates-title">
            <div className="panel-heading">
              <h2 id="corp-mandates-title">Ủy quyền & hạn mức (Mandates)</h2>
              <StatusBadge tone="neutral">SCOPED</StatusBadge>
            </div>
            <form className="bank-form" onSubmit={handleAddMandate} noValidate>
              <div className="form-grid">
                <label>
                  Membership ID <span aria-hidden="true">*</span>
                  <input
                    maxLength={36}
                    placeholder="Chọn từ bảng Members hoặc nhập UUID"
                    value={mandateMembershipId}
                    onChange={(event) => setMandateMembershipId(event.target.value)}
                    required
                  />
                </label>
                <label>
                  Mandate Scope <span aria-hidden="true">*</span>
                  <input
                    maxLength={64}
                    placeholder="PAYMENT_SUBMIT"
                    value={mandateScope}
                    onChange={(event) => setMandateScope(event.target.value.toUpperCase())}
                    required
                  />
                </label>
              </div>
              <div className="form-actions">
                <button className="bank-button" disabled={busy} type="submit">
                  Cấp Mandate
                </button>
              </div>
            </form>

            {mandates.length === 0 ? (
              <div className="state-box">Chưa có mandate nào hiển thị cho tài khoản hiện tại trong tổ chức này.</div>
            ) : (
              <div className="data-table-scroll">
                <table className="data-table">
                  <thead>
                    <tr>
                      <th>Mandate ID</th>
                      <th>Membership ID</th>
                      <th>Scope</th>
                      <th>Trạng thái</th>
                      <th>Tạo lúc</th>
                    </tr>
                  </thead>
                  <tbody>
                    {mandates.map((mandate) => (
                      <tr key={mandate.mandateId}>
                        <td><code>{mandate.mandateId.slice(0, 8)}…</code></td>
                        <td><code>{mandate.membershipId.slice(0, 8)}…</code></td>
                        <td><strong>{mandate.mandateScope}</strong></td>
                        <td><StatusBadge tone={mandate.status === "ACTIVE" ? "success" : "neutral"}>{mandate.status}</StatusBadge></td>
                        <td>{formatDate(mandate.createdAt)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      ) : null}
    </div>
  );
}
