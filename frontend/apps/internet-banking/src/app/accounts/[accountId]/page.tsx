import { isUuid } from "@corebank/api-contracts/account-opening";
import { auth } from "@/auth";
import { AccountDetailPanel } from "@/components/account-detail-panel";
import { InternetBankingShell } from "@/components/channel";
import { notFound, redirect } from "next/navigation";

export default async function AccountDetailPage(
  { params }: { params: Promise<{ accountId: string }> },
) {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  const { accountId } = await params;
  if (!isUuid(accountId)) notFound();
  return (
    <InternetBankingShell
      activeHref="/accounts"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">ACCOUNT DETAIL</p>
          <h1>Chi tiết tài khoản</h1>
          <p>Số dư đã ghi sổ từ Ledger và các giao dịch nội bộ gần nhất liên quan tới tài khoản này.</p>
        </div>
      </header>
      <AccountDetailPanel accountId={accountId} />
    </InternetBankingShell>
  );
}
