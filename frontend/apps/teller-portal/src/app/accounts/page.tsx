import { ChannelShell } from "@corebank/ui/channel-shell";
import { StaffAccountWorkspace } from "@/components/staff-account-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function TellerAccountsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian giao dịch tại quầy"
      navigation={tellerNavigation}
      activeHref="/accounts"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">ACCOUNT LOOKUP</p>
          <h1>Tra cứu tài khoản</h1>
          <p>
            Tra cứu trạng thái và định danh đã che của các tài khoản khách hàng thuộc phạm vi chi nhánh được giao.
          </p>
        </div>
      </header>
      <section className="branch-context" aria-labelledby="teller-accounts-branch-title">
        <div>
          <strong id="teller-accounts-branch-title">Ngữ cảnh chi nhánh</strong>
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
