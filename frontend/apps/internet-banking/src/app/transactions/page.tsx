import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { TransactionHistoryWorkspace } from "@/components/transaction-history-workspace";
import { redirect } from "next/navigation";

export default async function TransactionsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <InternetBankingShell
      activeHref="/transactions"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">TRANSACTION HISTORY</p>
          <h1>Lịch sử giao dịch</h1>
          <p>
            Tra cứu các giao dịch chuyển tiền nội bộ đã khởi tạo từ tài khoản của bạn. Dữ liệu được lấy trực tiếp từ{" "}
            <code>transfer-service</code> theo đúng phạm vi chủ sở hữu.
          </p>
        </div>
      </header>
      <TransactionHistoryWorkspace />
    </InternetBankingShell>
  );
}
