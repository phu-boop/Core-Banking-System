import { ChannelShell } from "@corebank/ui/channel-shell";
import { AdminRequestDetail } from "@/components/admin-request-detail";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { isUuid } from "@corebank/api-contracts/user-provisioning";
import { adminNavigation } from "@/lib/navigation.mjs";
import { notFound, redirect } from "next/navigation";

export default async function UserProvisioningRequestDetailPage({
  params,
}: {
  params: Promise<{ requestId: string }>;
}) {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  const { requestId } = await params;
  if (!isUuid(requestId)) notFound();
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={adminNavigation}
      activeHref="/user-provisioning"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">USER PROVISIONING</p>
          <h1>Chi tiết & xử lý yêu cầu</h1>
          <p>
            Trạng thái do Identity Provisioner trả về. Khối thao tác hiển thị theo trạng thái yêu cầu; quyền và
            separation of duties luôn được backend xác minh.
          </p>
        </div>
      </header>
      <AdminRequestDetail requestId={requestId} />
    </ChannelShell>
  );
}
