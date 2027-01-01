import { ChannelShell } from "@corebank/ui/channel-shell";
import { CashHistoryWorkspace } from "@/components/cash-history-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function CashHistoryPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian tác nghiệp tại quầy"
      navigation={tellerNavigation}
      activeHref="/history"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">TELLER CASH</p>
          <h1>Lịch sử giao dịch tiền mặt</h1>
          <p>Danh sách giao dịch trong phạm vi chi nhánh và hỗ trợ đối soát các bản ghi <code>UNKNOWN</code>.</p>
        </div>
      </header>
      <CashHistoryWorkspace />
    </ChannelShell>
  );
}
