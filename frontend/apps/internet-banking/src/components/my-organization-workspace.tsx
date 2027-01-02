"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";

type OrgSummary = {
  organizationId: string;
  partyId?: string;
  name?: string;
  status?: string;
};

type Membership = {
  membershipId: string;
  userId?: string;
  roleCode?: string;
  status?: string;
};

type Mandate = {
  mandateId: string;
  membershipId?: string;
  mandateType?: string;
  maxAmount?: number | string | null;
  currency?: string | null;
  status?: string;
};

export function MyOrganizationWorkspace() {
  const [orgs, setOrgs] = useState<OrgSummary[]>([]);
  const [selectedOrgId, setSelectedOrgId] = useState("");
  const [memberships, setMemberships] = useState<Membership[]>([]);
  const [mandates, setMandates] = useState<Mandate[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadedOrgId, setLoadedOrgId] = useState<string>("");
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    void fetch("/api/corporate/organizations/current", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active) return;
        if (!response.ok) {
          setError(
            response.status === 503
              ? "Corporate Service chưa sẵn sàng hoặc chưa cấu hình CORPORATE_SERVICE_BASE_URL."
              : "Không thể tải danh sách tổ chức doanh nghiệp của bạn.",
          );
          setLoading(false);
          return;
        }
        const data = (await response.json()) as { items?: OrgSummary[] };
        if (!active) return;
        const list = Array.isArray(data.items) ? data.items : [];
        setOrgs(list);
        if (list.length > 0 && list[0]?.organizationId) {
          setSelectedOrgId(list[0].organizationId);
        }
        setLoading(false);
      })
      .catch(() => {
        if (active) {
          setError("Tạm thời không kết nối được Corporate Service.");
          setLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!selectedOrgId) return;
    let active = true;
    void fetch(`/api/corporate/organizations/${selectedOrgId}/me`, { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active) return;
        if (!response.ok) {
          setMemberships([]);
          setMandates([]);
          setLoadedOrgId(selectedOrgId);
          return;
        }
        const data = (await response.json()) as { memberships?: Membership[]; mandates?: Mandate[] };
        if (!active) return;
        setMemberships(Array.isArray(data.memberships) ? data.memberships : []);
        setMandates(Array.isArray(data.mandates) ? data.mandates : []);
        setLoadedOrgId(selectedOrgId);
      })
      .catch(() => {
        if (active) setLoadedOrgId(selectedOrgId);
      });
    return () => {
      active = false;
    };
  }, [selectedOrgId]);

  const detailLoading = Boolean(selectedOrgId) && loadedOrgId !== selectedOrgId;

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="my-orgs-title">
        <div className="panel-heading">
          <h2 id="my-orgs-title">Tổ chức doanh nghiệp của bạn</h2>
          <Link className="bank-button secondary" href="/corporate">Chuyển tiền doanh nghiệp</Link>
        </div>

        {error ? <div className="state-box" role="alert"><p className="field-error" style={{ margin: 0 }}>{error}</p></div> : null}

        {loading ? (
          <div className="state-box" role="status">Đang tải thông tin tổ chức…</div>
        ) : orgs.length === 0 ? (
          <div className="state-box">Bạn chưa thuộc tổ chức doanh nghiệp nào.</div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Tên / Organization ID</th>
                  <th>Trạng thái</th>
                  <th>Chi tiết</th>
                </tr>
              </thead>
              <tbody>
                {orgs.map((org) => (
                  <tr key={org.organizationId}>
                    <td>
                      <strong>{org.name ?? "Doanh nghiệp"}</strong>
                      <div><code>{org.organizationId}</code></div>
                    </td>
                    <td><StatusBadge tone={org.status === "ACTIVE" ? "success" : "neutral"}>{org.status ?? "—"}</StatusBadge></td>
                    <td>
                      <button
                        className="link-button"
                        type="button"
                        onClick={() => setSelectedOrgId(org.organizationId)}
                      >
                        {selectedOrgId === org.organizationId ? "Đang xem" : "Xem quyền"}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {selectedOrgId ? (
        <section className="bank-panel" aria-labelledby="org-me-title">
          <div className="panel-heading">
            <h2 id="org-me-title">Vai trò & Ủy quyền (Mandates) của tôi</h2>
            <code>{selectedOrgId}</code>
          </div>
          {detailLoading ? (
            <div className="state-box" role="status">Đang tải vai trò & mandates…</div>
          ) : (
            <div style={{ display: "grid", gap: "1rem", padding: "0 22px 20px" }}>
              <div>
                <h3>Memberships ({memberships.length})</h3>
                {memberships.length === 0 ? (
                  <p className="muted-note">Chưa có bản ghi membership hiển thị.</p>
                ) : (
                  <ul style={{ margin: 0, paddingLeft: 18 }}>
                    {memberships.map((m) => (
                      <li key={m.membershipId}>
                        <strong>{m.roleCode ?? "MEMBER"}</strong> · {m.status ?? "—"} · <code>{m.membershipId}</code>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
              <div>
                <h3>Mandates ({mandates.length})</h3>
                {mandates.length === 0 ? (
                  <p className="muted-note">Chưa có mandate nào được cấp cho bạn.</p>
                ) : (
                  <ul style={{ margin: 0, paddingLeft: 18 }}>
                    {mandates.map((md) => (
                      <li key={md.mandateId}>
                        <strong>{md.mandateType ?? "MANDATE"}</strong> ·{" "}
                        {md.maxAmount !== undefined && md.maxAmount !== null ? `Tối đa ${md.maxAmount} ${md.currency ?? ""}` : "Không giới hạn"} ·{" "}
                        {md.status ?? "—"}
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </div>
          )}
        </section>
      ) : null}
    </div>
  );
}
