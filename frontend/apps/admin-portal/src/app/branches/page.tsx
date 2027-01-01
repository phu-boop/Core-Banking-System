import { ChannelShell } from "@corebank/ui/channel-shell";
import { BranchManagementWorkspace } from "@/components/branch-management-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function BranchManagementPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={adminNavigation}
      activeHref="/branches"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">BRANCH CATALOG</p>
          <h1>Quản lý danh mục chi nhánh</h1>
          <p>
            Tra cứu chi nhánh trong phạm vi <code>branch:read</code> và khởi tạo chi nhánh mới
            khi có role <code>branch-service:branch-catalog-admin</code>.
          </p>
        </div>
      </header>
      <BranchManagementWorkspace />
    </ChannelShell>
  );
}
