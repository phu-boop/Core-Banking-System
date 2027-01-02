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
          <p className="eyebrow">USER PROVISIONING · MAKER–CHECKER</p>
          <h1>Tạo yêu cầu user khách hàng</h1>
          <p>
            Lập yêu cầu onboarding khách hàng mới hoặc gắn tài khoản đăng nhập vào hồ sơ Party sẵn có.
          </p>
          <div className="up-flow-strip" aria-label="Quy trình xử lý">
            <span className="up-flow-step">1. Teller lập yêu cầu</span>
            <span className="up-flow-arrow" aria-hidden="true">→</span>
            <span className="up-flow-step">2. Branch Manager duyệt</span>
            <span className="up-flow-arrow" aria-hidden="true">→</span>
            <span className="up-flow-step">3. IAM Operator apply &amp; kích hoạt</span>
          </div>
        </div>
      </header>
      <section className="branch-context" aria-labelledby="provisioning-branch-title">
        <div>
          <strong id="provisioning-branch-title">Chi nhánh được bảo vệ phía server</strong>
          <p>
            Mã chi nhánh tự động gắn từ cấu hình BFF (<code>USER_PROVISIONING_BRANCH_ID</code>). Backend kiểm tra
            quyền <code>user-provisioning:request</code> trước khi ghi nhận.
          </p>
        </div>
        <span className="status-badge status-warning">SERVER-ENFORCED</span>
      </section>
      <UserProvisioningWorkspace />
    </ChannelShell>
  );
}
