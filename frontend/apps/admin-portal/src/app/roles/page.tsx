import { ChannelShell } from "@corebank/ui/channel-shell";
import { RoleManagementWorkspace } from "@/components/role-management-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function RolesManagementPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian quản trị và kiểm soát"
      navigation={adminNavigation}
      activeHref="/roles"
      userName={session.user?.name ?? session.user?.email ?? "Quản trị viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">ACCESS GOVERNANCE</p>
          <h1>Quản lý Roles & Permissions</h1>
          <p>
            Tra cứu danh mục role version đã publish, lập yêu cầu gán / thu hồi quyền có kiểm tra trước (dry-run),
            phê duyệt và áp dụng theo cơ chế tách biệt trách nhiệm (maker–checker).
          </p>
        </div>
      </header>
      <RoleManagementWorkspace />
    </ChannelShell>
  );
}
