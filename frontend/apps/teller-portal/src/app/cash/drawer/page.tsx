import { ChannelShell } from "@corebank/ui/channel-shell";
import { CashDrawerWorkspace } from "@/components/cash-drawer-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function CashDrawerPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian giao dịch tại quầy"
      navigation={tellerNavigation}
      activeHref="/cash/drawer"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">CASH DRAWER</p>
          <h1>Quản lý quỹ tiền mặt & chốt cuối ngày</h1>
          <p>
            Xem trạng thái quỹ tiền mặt chi nhánh, tổng thu/chi trong ngày và thực hiện mở/đóng quỹ cuối ngày
            (yêu cầu quyền <code>cash:approve</code>).
          </p>
        </div>
      </header>
      <CashDrawerWorkspace />
    </ChannelShell>
  );
}
