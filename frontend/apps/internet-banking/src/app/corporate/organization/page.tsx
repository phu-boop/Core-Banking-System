import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { MyOrganizationWorkspace } from "@/components/my-organization-workspace";
import { redirect } from "next/navigation";

export default async function CorporateOrganizationPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <InternetBankingShell
      activeHref="/corporate/organization"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">CORPORATE PROFILE</p>
          <h1>Tổ chức doanh nghiệp của tôi</h1>
          <p>Tra cứu mã tổ chức, vai trò thành viên (membership) và quyền phê duyệt (mandates) từ <code>corporate-service</code>.</p>
        </div>
      </header>
      <MyOrganizationWorkspace />
    </InternetBankingShell>
  );
}
