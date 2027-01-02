import { ChannelShell } from "@corebank/ui/channel-shell";
import { AdminUsersWorkspace } from "@/components/admin-users-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function AdminUsersPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian quản trị và kiểm soát"
      navigation={adminNavigation}
      activeHref="/users"
      userName={session.user?.name ?? session.user?.email ?? "Quản trị viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">IDENTITY DIRECTORY</p>
          <h1>Danh bạ người dùng</h1>
          <p>
            Tra cứu trạng thái Identity mapping, Party liên kết và lịch sử gán role hiện hành theo quyền đọc danh bạ
            quản trị (<code>identity-admin-directory-reader</code>).
          </p>
        </div>
      </header>
      <AdminUsersWorkspace />
    </ChannelShell>
  );
}
