import { ChannelShell } from "@corebank/ui/channel-shell";
import { AccountLifecycleWorkspace } from "@/components/account-lifecycle-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function AccountLifecyclePage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian giao dịch tại quầy"
      navigation={tellerNavigation}
      activeHref="/accounts/lifecycle"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">ACCOUNT LIFECYCLE</p>
          <h1>Khóa / Mở khóa / Đóng tài khoản</h1>
          <p>
            Giao dịch viên gửi yêu cầu thay đổi trạng thái tài khoản khách hàng theo quy trình maker-checker.
            Thay đổi chỉ có hiệu lực sau khi Branch Manager phê duyệt.
          </p>
        </div>
      </header>
      <AccountLifecycleWorkspace />
    </ChannelShell>
  );
}
