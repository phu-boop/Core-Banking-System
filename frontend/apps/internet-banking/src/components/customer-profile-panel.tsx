"use client";

import { useEffect, useState } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";

type Grant = {
  permission: string;
  scopeType: string;
  scopeId: string;
};

type IdentityProfile = {
  userId: string;
  partyId: string | null;
  status: string;
  grants?: Grant[];
};

export function CustomerProfilePanel({
  name,
  email,
  accountConsoleUrl,
}: {
  name?: string | null;
  email?: string | null;
  accountConsoleUrl?: string | null;
}) {
  const [profile, setProfile] = useState<IdentityProfile | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    void fetch("/api/profile", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active) return;
        if (!response.ok) {
          setError(
            response.status === 503
              ? "BFF chưa cấu hình IDENTITY_SERVICE_BASE_URL (503)."
              : "Không thể tải hồ sơ định danh từ Identity Service.",
          );
          return;
        }
        const data = (await response.json()) as IdentityProfile;
        if (active) setProfile(data);
      })
      .catch(() => {
        if (active) setError("Tạm thời không kết nối được Identity Service (503).");
      });
    return () => {
      active = false;
    };
  }, []);

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="profile-session-title">
        <div className="panel-heading">
          <h2 id="profile-session-title">Thông tin tài khoản đăng nhập</h2>
          <StatusBadge tone="success">OIDC SESSION</StatusBadge>
        </div>
        <div className="form-grid" style={{ padding: "0 22px 18px" }}>
          <div><p className="muted-note">Tên hiển thị</p><strong>{name ?? "—"}</strong></div>
          <div><p className="muted-note">Email</p><strong>{email ?? "—"}</strong></div>
        </div>
        {accountConsoleUrl ? (
          <div className="form-actions" style={{ padding: "0 22px 18px" }}>
            <a
              className="bank-button secondary"
              href={accountConsoleUrl}
              rel="noopener noreferrer"
              target="_blank"
            >
              Đổi mật khẩu & Quản lý bảo mật (Keycloak)
            </a>
          </div>
        ) : null}
      </section>

      <section className="bank-panel" aria-labelledby="profile-identity-title">
        <div className="panel-heading">
          <h2 id="profile-identity-title">Định danh Core Banking (Identity)</h2>
          {profile ? (
            <StatusBadge tone={profile.status === "ACTIVE" ? "success" : "warning"}>
              {profile.status}
            </StatusBadge>
          ) : null}
        </div>
        {error ? (
          <div className="state-box" role="alert"><p className="field-error" style={{ margin: 0 }}>{error}</p></div>
        ) : !profile ? (
          <div className="state-box" role="status">Đang tải hồ sơ định danh…</div>
        ) : (
          <>
            <div className="form-grid" style={{ padding: "0 22px 18px" }}>
              <div><p className="muted-note">User ID</p><code>{profile.userId}</code></div>
              <div><p className="muted-note">Party ID</p><code>{profile.partyId ?? "—"}</code></div>
            </div>
            <div className="data-table-scroll">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Quyền (Permission)</th>
                    <th>Phạm vi (Scope Type)</th>
                    <th>Scope ID</th>
                  </tr>
                </thead>
                <tbody>
                  {(profile.grants ?? []).length === 0 ? (
                    <tr><td colSpan={3} className="muted-note">Chưa có grant hiệu lực.</td></tr>
                  ) : (
                    (profile.grants ?? []).map((grant, idx) => (
                      <tr key={`${grant.permission}-${grant.scopeId}-${idx}`}>
                        <td><strong>{grant.permission}</strong></td>
                        <td>{grant.scopeType}</td>
                        <td><code>{grant.scopeId}</code></td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </>
        )}
      </section>
    </div>
  );
}
