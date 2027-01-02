import { ChannelShell } from "@corebank/ui/channel-shell";
import { NotificationOpsWorkspace } from "@/components/notification-ops-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function NotificationOpsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian quản trị và kiểm soát"
      navigation={adminNavigation}
      activeHref="/notifications"
      userName={session.user?.name ?? session.user?.email ?? "Quản trị viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">NOTIFICATION OPS</p>
          <h1>Tra cứu & gửi lại thông báo</h1>
          <p>
            Kiểm tra trạng thái gửi email/OTP, xem chi tiết các lượt thử (attempts) và kích hoạt gửi lại trên{" "}
            <code>notification-service</code>.
          </p>
        </div>
      </header>
      <NotificationOpsWorkspace />
    </ChannelShell>
  );
}
