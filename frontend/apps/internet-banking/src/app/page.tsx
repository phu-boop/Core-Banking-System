import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { AccountDirectory } from "@/components/account-directory";
import { DashboardSummary } from "@/components/dashboard-summary";
import { redirect } from "next/navigation";

export default async function DashboardPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  const userName = session.user?.name ?? session.user?.email ?? "Khách hàng";

  return (
    <InternetBankingShell activeHref="/" userName={userName}>
      <header className="page-heading customer-salutation">
        <div>
          <p className="eyebrow">NGÂN HÀNG SỐ CÁ NHÂN</p>
          <h1>Xin chào, {userName}</h1>
          <p>Tổng quan tài khoản và thông báo được tải từ dịch vụ ngân hàng.</p>
        </div>
      </header>
      <DashboardSummary />
      <AccountDirectory limit={3} />
      <p className="muted-note dashboard-notice" role="note">
        Chỉ hiển thị số dư đã ghi sổ do Ledger xác nhận. Đây không phải số dư khả dụng; số dư không tải được sẽ không bị thay bằng 0.
      </p>
    </InternetBankingShell>
  );
}
