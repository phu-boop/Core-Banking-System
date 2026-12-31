import { ChannelShell } from "@corebank/ui/channel-shell";
import { CorporateApprovalsWorkspace } from "@/components/corporate-approvals-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function CorporateApprovalsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={adminNavigation}
      activeHref="/corporate/approvals"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">CORPORATE APPROVAL</p>
          <h1>Quản lý Policy &amp; Duyệt doanh nghiệp</h1>
          <p>
            Cấu hình approval policy nhiều cấp bất biến và xử lý tuần tự các yêu cầu phê duyệt doanh nghiệp
            theo nguyên tắc maker-checker và Mandate ACTIVE.
          </p>
        </div>
      </header>
      <CorporateApprovalsWorkspace />
    </ChannelShell>
  );
}
