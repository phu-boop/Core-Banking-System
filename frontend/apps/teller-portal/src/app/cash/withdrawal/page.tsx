import { ChannelShell } from "@corebank/ui/channel-shell";
import { CashCounterForm } from "@/components/cash-counter-form";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function CashWithdrawalPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian tác nghiệp tại quầy"
      navigation={tellerNavigation}
      activeHref="/cash/withdrawal"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">TELLER CASH</p>
          <h1>Rút tiền mặt tại quầy</h1>
          <p>Kiểm tra đủ số dư khả dụng nguyên tử trên Ledger; rút ≥ 50.000.000 VND chuyển duyệt Maker–Checker.</p>
        </div>
      </header>
      <CashCounterForm type="WITHDRAWAL" />
    </ChannelShell>
  );
}
