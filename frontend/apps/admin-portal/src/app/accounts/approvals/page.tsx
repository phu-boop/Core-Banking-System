import { ChannelShell } from "@corebank/ui/channel-shell";
import { AccountOpeningApprovals } from "@/components/account-opening-approvals";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function AccountOpeningApprovalsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={adminNavigation}
      activeHref="/accounts/approvals"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">ACCOUNT OPENING — APPROVAL</p>
          <h1>Duyệt yêu cầu mở tài khoản</h1>
          <p>
            Branch Manager xem yêu cầu mở tài khoản thanh toán VND theo chi nhánh được cấu hình ở BFF và thực hiện
            APPROVE hoặc REJECT kèm lý do. Backend kiểm tra grant, maker-checker và tạo tài khoản nguyên tử khi duyệt.
          </p>
        </div>
      </header>
      <section className="branch-context" aria-labelledby="account-approval-branch-title">
        <div>
          <strong id="account-approval-branch-title">Ngữ cảnh chi nhánh</strong>
          <p>
            Chi nhánh được BFF gắn từ cấu hình server-side (<code>ACCOUNT_OPENING_BRANCH_ID</code> hoặc{" "}
            <code>USER_PROVISIONING_BRANCH_ID</code>). Backend vẫn xác minh grant{" "}
            <code>account-opening:approve</code> và maker-checker trên đúng chi nhánh này.
          </p>
        </div>
        <span className="status-badge status-warning">SERVER-ENFORCED</span>
      </section>
      <AccountOpeningApprovals />
    </ChannelShell>
  );
}
