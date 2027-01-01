import { ChannelShell } from "@corebank/ui/channel-shell";
import { CashReceiptWorkspace } from "@/components/cash-receipt-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function CashReceiptsPage({
  searchParams,
}: {
  searchParams: Promise<{ receiptId?: string }>;
}) {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  const { receiptId } = await searchParams;
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian tác nghiệp tại quầy"
      navigation={tellerNavigation}
      activeHref="/receipts"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">CASH RECEIPTS</p>
          <h1>Biên nhận giao dịch tiền mặt</h1>
          <p>Tra cứu biên nhận bất biến (chỉ phát hành khi <code>POSTED</code>) và in lại bản sao có audit.</p>
        </div>
      </header>
      <CashReceiptWorkspace initialReceiptId={receiptId ?? ""} />
    </ChannelShell>
  );
}
