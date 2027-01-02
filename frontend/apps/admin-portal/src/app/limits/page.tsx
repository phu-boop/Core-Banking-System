import { ChannelShell } from "@corebank/ui/channel-shell";
import { TransferLimitsWorkspace } from "@/components/transfer-limits-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function TransferLimitsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian quản trị và kiểm soát"
      navigation={adminNavigation}
      activeHref="/limits"
      userName={session.user?.name ?? session.user?.email ?? "Quản trị viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">LIMITS & FEES</p>
          <h1>Hạn mức giao dịch & biểu phí</h1>
          <p>Quản lý hạn mức mỗi lần / mỗi ngày và cấu trúc phí VND trên <code>transfer-service</code>.</p>
        </div>
      </header>
      <TransferLimitsWorkspace />
    </ChannelShell>
  );
}
