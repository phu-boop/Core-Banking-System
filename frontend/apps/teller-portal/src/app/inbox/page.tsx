import { ChannelShell } from "@corebank/ui/channel-shell";
import { StaffInboxWorkspace } from "@/components/staff-inbox-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function TellerInboxPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian giao dịch tại quầy"
      navigation={tellerNavigation}
      activeHref="/inbox"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">INBOX</p>
          <h1>Hộp thư thông báo nội bộ</h1>
          <p>
            Theo dõi các thông báo gửi riêng cho tài khoản giao dịch viên từ <code>notification-service</code>{" "}
            và đánh dấu đã đọc.
          </p>
        </div>
      </header>
      <StaffInboxWorkspace />
    </ChannelShell>
  );
}
