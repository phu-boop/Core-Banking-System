import { ChannelShell } from "@corebank/ui/channel-shell";
import { UserProvisioningWorkspace } from "@/components/user-provisioning-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function UserProvisioningPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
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
          <h1>Tạo yêu cầu user khách hàng</h1>
          <p>
            Tạo yêu cầu onboarding cho khách hàng mới hoặc liên kết Party có sẵn. Mọi thao tác đi qua BFF server-side;
            backend kiểm tra Identity mapping, branch grant và maker-checker.
          </p>
        </div>
      </header>
      <section className="branch-context" aria-labelledby="provisioning-branch-title">
        <div>
          <strong id="provisioning-branch-title">Ngữ cảnh chi nhánh</strong>
          <p>
            Chi nhánh được BFF gắn từ cấu hình server-side (USER_PROVISIONING_BRANCH_ID) và không thể chọn từ trình
            duyệt. Backend vẫn xác minh grant <code>user-provisioning:request</code> trên đúng chi nhánh này.
          </p>
        </div>
        <span className="status-badge status-warning">SERVER-ENFORCED</span>
      </section>
      <UserProvisioningWorkspace />
    </ChannelShell>
  );
}
