import { ChannelShell } from "@corebank/ui/channel-shell";
import { CorporateOrgWorkspace } from "@/components/corporate-org-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function CorporateOrganizationsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian quản trị và kiểm soát"
      navigation={adminNavigation}
      activeHref="/corporate/organizations"
      userName={session.user?.name ?? session.user?.email ?? "Quản trị viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">CORPORATE GOVERNANCE</p>
          <h1>Tổ chức, Thành viên & Mandates</h1>
          <p>
            Tạo và tra cứu tổ chức doanh nghiệp từ Party <code>ORGANIZATION</code>, quản lý thành viên và cấp phạm vi
            ủy quyền (mandate) qua <code>corporate-service</code>.
          </p>
        </div>
      </header>
      <CorporateOrgWorkspace />
    </ChannelShell>
  );
}
