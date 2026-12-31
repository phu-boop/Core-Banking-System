import { ChannelShell } from "@corebank/ui/channel-shell";
import { AccountLifecycleApprovals } from "@/components/account-lifecycle-approvals";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function AccountLifecycleApprovalsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={adminNavigation}
      activeHref="/accounts/lifecycle-approvals"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">ACCOUNT LIFECYCLE — APPROVAL</p>
          <h1>Duyệt vòng đời tài khoản</h1>
          <p>
            Branch Manager phê duyệt hoặc từ chối yêu cầu Khóa / Mở khóa / Đóng tài khoản trong đúng phạm vi
            chi nhánh. Backend xác minh maker-checker và ghi nhận lịch sử bất biến.
          </p>
        </div>
      </header>
      <AccountLifecycleApprovals />
    </ChannelShell>
  );
}
