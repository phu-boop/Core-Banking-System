import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { P2pTransferForm } from "@/components/p2p-transfer-form";
import { redirect } from "next/navigation";

export default async function P2pTransferPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <InternetBankingShell
      activeHref="/transfers/p2p"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">P2P INTERNAL TRANSFER</p>
          <h1>Chuyển tiền cho người khác</h1>
          <p>Chuyển tiền VND tức thì tới tài khoản thanh toán đang hoạt động của khách hàng khác trong cùng hệ thống.</p>
        </div>
      </header>
      <P2pTransferForm />
    </InternetBankingShell>
  );
}
