import { ChannelShell } from "@corebank/ui/channel-shell";
import { LedgerOpsWorkspace } from "@/components/ledger-ops-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function LedgerOpsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian quản trị và kiểm soát"
      navigation={adminNavigation}
      activeHref="/ledger"
      userName={session.user?.name ?? session.user?.email ?? "Quản trị viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">LEDGER OPERATIONS</p>
          <h1>Tra cứu & Đảo bút toán Ledger</h1>
          <p>
            Tra cứu bút toán kép theo <code>journalId</code> / <code>operationKey</code> và thực hiện bút toán đảo bất
            biến khi có quyền <code>ledger-journal-reverser</code>.
          </p>
        </div>
      </header>
      <LedgerOpsWorkspace />
    </ChannelShell>
  );
}
