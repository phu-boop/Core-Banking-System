import { ChannelShell } from "@corebank/ui/channel-shell";
import { ReportingWorkspace } from "@/components/reporting-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function ReportingPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={adminNavigation}
      activeHref="/reports"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">REPORTING</p>
          <h1>Báo cáo &amp; Export có kiểm soát</h1>
          <p>
            Truy vấn read-model projection kèm <code>sourceWatermark</code> và tạo export job
            (CSV/JSON) có chống trùng bằng <code>exportKey</code>.
          </p>
        </div>
      </header>
      <ReportingWorkspace />
    </ChannelShell>
  );
}
