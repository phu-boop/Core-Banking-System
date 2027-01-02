import { ChannelShell } from "@corebank/ui/channel-shell";
import { OperationsMonitorWorkspace } from "@/components/operations-monitor-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function OperationsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian quản trị và kiểm soát"
      navigation={adminNavigation}
      activeHref="/operations"
      userName={session.user?.name ?? session.user?.email ?? "Quản trị viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">OPERATIONS MONITORING</p>
          <h1>Giám sát vận hành</h1>
          <p>
            Theo dõi tình trạng sức khỏe tổng hợp của toàn bộ microservices qua lớp BFF server-side, kèm lối tắt sang
            đối soát payment, báo cáo vận hành và tra cứu audit.
          </p>
        </div>
      </header>
      <OperationsMonitorWorkspace />
    </ChannelShell>
  );
}
