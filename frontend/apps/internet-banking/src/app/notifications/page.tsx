import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { NotificationInbox } from "@/components/notification-inbox";
import { redirect } from "next/navigation";

export default async function NotificationsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <InternetBankingShell
      activeHref="/notifications"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div><p className="eyebrow">HỘP THƯ CÁ NHÂN</p><h1>Thông báo</h1><p>Thông báo và trạng thái đọc được tải từ Notification Service.</p></div>
      </header>
      <NotificationInbox />
    </InternetBankingShell>
  );
}
