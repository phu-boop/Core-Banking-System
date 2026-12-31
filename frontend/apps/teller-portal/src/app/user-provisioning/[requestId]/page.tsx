import { ChannelShell } from "@corebank/ui/channel-shell";
import { ProvisioningRequestDetail } from "@/components/provisioning-request-detail";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { isUuid } from "@corebank/api-contracts/user-provisioning";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { notFound, redirect } from "next/navigation";

export default async function UserProvisioningRequestPage({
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
      appName="TELLER PORTAL"
      appDescription="Không gian giao dịch tại quầy"
      navigation={tellerNavigation}
      activeHref="/user-provisioning"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">USER PROVISIONING</p>
          <h1>Chi tiết yêu cầu</h1>
          <p>Trạng thái và kết quả xử lý do Identity Provisioner trả về; dữ liệu nhạy cảm được BFF che bớt.</p>
        </div>
      </header>
      <ProvisioningRequestDetail requestId={requestId} />
    </ChannelShell>
  );
}
