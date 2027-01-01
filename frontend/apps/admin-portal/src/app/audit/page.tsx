import { ChannelShell } from "@corebank/ui/channel-shell";
import { AuditSearchWorkspace } from "@/components/audit-search-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function AuditSearchPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={adminNavigation}
      activeHref="/audit"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">AUDIT TRAIL</p>
          <h1>Tra cứu bản ghi kiểm toán</h1>
          <p>
            Tìm kiếm sự kiện kiểm toán bất biến theo actor, tài nguyên, tổ chức hoặc chi nhánh.
            Yêu cầu quyền <code>audit:read</code> từ Audit Service.
          </p>
        </div>
      </header>
      <AuditSearchWorkspace />
    </ChannelShell>
  );
}
