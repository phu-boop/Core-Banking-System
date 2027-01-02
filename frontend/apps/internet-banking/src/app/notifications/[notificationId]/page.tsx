import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { NotificationInbox } from "@/components/notification-inbox";
import { redirect } from "next/navigation";

export default async function NotificationDetailPage({
  params,
}: {
  params: Promise<{ notificationId: string }>;
}) {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  const { notificationId } = await params;
  return (
    <InternetBankingShell
      activeHref="/notifications"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading"><div><p className="eyebrow">HỘP THƯ CÁ NHÂN</p><h1>Chi tiết thông báo</h1></div></header>
      <NotificationInbox notificationId={notificationId} />
    </InternetBankingShell>
  );
}
