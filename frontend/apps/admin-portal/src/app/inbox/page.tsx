import { ChannelShell } from "@corebank/ui/channel-shell";
import { StaffInboxWorkspace } from "@/components/staff-inbox-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function AdminInboxPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian quản trị và kiểm soát"
      navigation={adminNavigation}
      activeHref="/inbox"
      userName={session.user?.name ?? session.user?.email ?? "Quản trị viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">INBOX</p>
          <h1>Hộp thư thông báo nội bộ</h1>
          <p>
            Theo dõi các thông báo gửi riêng cho tài khoản quản trị từ <code>notification-service</code>{" "}
            và đánh dấu đã đọc.
          </p>
        </div>
      </header>
      <StaffInboxWorkspace />
    </ChannelShell>
  );
}
