import { ChannelShell } from "@corebank/ui/channel-shell";
import { CashApprovalsWorkspace } from "@/components/cash-approvals-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function CashApprovalsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={adminNavigation}
      activeHref="/cash/approvals"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">CASH APPROVAL</p>
          <h1>Duyệt rút tiền mặt vượt ngưỡng</h1>
          <p>Phê duyệt hoặc từ chối lệnh rút tiền mặt ≥ 50.000.000 VND theo nguyên tắc Maker–Checker.</p>
        </div>
      </header>
      <CashApprovalsWorkspace />
    </ChannelShell>
  );
}
