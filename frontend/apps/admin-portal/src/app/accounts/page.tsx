import { ChannelShell } from "@corebank/ui/channel-shell";
import { StaffAccountWorkspace } from "@/components/staff-account-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function AdminAccountsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian quản trị và kiểm soát"
      navigation={adminNavigation}
      activeHref="/accounts"
      userName={session.user?.name ?? session.user?.email ?? "Quản trị viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">ACCOUNT OPERATIONS</p>
          <h1>Tra cứu & vận hành tài khoản</h1>
          <p>
            Xem danh sách tài khoản (số tài khoản đã mask) thuộc phạm vi chi nhánh được phân quyền và đi tới màn hình
            phê duyệt vòng đời hoặc đối chiếu audit.
          </p>
        </div>
      </header>
      <section className="branch-context" aria-labelledby="admin-accounts-branch-title">
        <div>
          <strong id="admin-accounts-branch-title">Ngữ cảnh chi nhánh</strong>
          <p>
            BFF tự động gắn chi nhánh từ cấu hình server-side (<code>ACCOUNT_OPENING_BRANCH_ID</code> hoặc{" "}
            <code>USER_PROVISIONING_BRANCH_ID</code>). Backend kiểm tra grant{" "}
            <code>account-opening</code> / <code>account-lifecycle</code> trên đúng chi nhánh.
          </p>
        </div>
        <span className="status-badge status-warning">SERVER-ENFORCED</span>
      </section>
      <StaffAccountWorkspace />
    </ChannelShell>
  );
}
