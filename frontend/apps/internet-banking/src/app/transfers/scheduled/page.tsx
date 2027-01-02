import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { ScheduledTransfersWorkspace } from "@/components/scheduled-transfers-workspace";
import { redirect } from "next/navigation";

export default async function ScheduledTransfersPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <InternetBankingShell
      activeHref="/transfers/scheduled"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">STANDING ORDERS</p>
          <h1>Chuyển tiền định kỳ & hẹn giờ</h1>
          <p>Quản lý lịch chuyển tiền VND tự động (một lần, hằng ngày, hằng tuần hoặc hằng tháng).</p>
        </div>
      </header>
      <ScheduledTransfersWorkspace />
    </InternetBankingShell>
  );
}
