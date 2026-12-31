import { ChannelShell } from "@corebank/ui/channel-shell";
import { AccountOpeningWorkspace } from "@/components/account-opening-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function AccountOpeningPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian giao dịch tại quầy"
      navigation={tellerNavigation}
      activeHref="/accounts/open"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">ACCOUNT OPENING</p>
          <h1>Mở tài khoản khách hàng</h1>
          <p>
            Giao dịch viên khởi tạo yêu cầu mở tài khoản thanh toán VND cho khách hàng cá nhân đã xác minh KYC.
            Tài khoản chỉ được tạo sau khi người có thẩm quyền khác phê duyệt.
          </p>
        </div>
      </header>
      <section className="branch-context" aria-labelledby="account-opening-branch-title">
        <div>
          <strong id="account-opening-branch-title">Ngữ cảnh chi nhánh</strong>
          <p>
            Chi nhánh được BFF gắn từ cấu hình server-side (<code>ACCOUNT_OPENING_BRANCH_ID</code> hoặc{" "}
            <code>USER_PROVISIONING_BRANCH_ID</code>). Backend xác minh grant{" "}
            <code>account-opening:request</code> trên đúng chi nhánh này.
          </p>
        </div>
        <span className="status-badge status-warning">SERVER-ENFORCED</span>
      </section>
      <AccountOpeningWorkspace />
    </ChannelShell>
  );
}
