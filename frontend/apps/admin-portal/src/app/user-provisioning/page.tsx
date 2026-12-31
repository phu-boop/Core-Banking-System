import { ChannelShell } from "@corebank/ui/channel-shell";
import { ProvisioningRequestListPanel } from "@/components/provisioning-request-list-panel";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function UserProvisioningApprovalPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={adminNavigation}
      activeHref="/user-provisioning"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">USER PROVISIONING — APPROVAL</p>
          <h1>Duyệt yêu cầu tạo user</h1>
          <p>
            Branch Manager xem yêu cầu theo chi nhánh được cấu hình ở BFF và mở chi tiết để APPROVE hoặc REJECT kèm
            lý do. Backend kiểm tra grant, maker-checker và trạng thái yêu cầu.
          </p>
        </div>
      </header>
      <section className="branch-context" aria-labelledby="approval-branch-title">
        <div>
          <strong id="approval-branch-title">Ngữ cảnh chi nhánh</strong>
          <p>
            Chi nhánh được BFF gắn từ cấu hình server-side (USER_PROVISIONING_BRANCH_ID). Giao diện không cho chọn chi
            nhánh khác; backend vẫn xác minh grant <code>user-provisioning:approve</code> trên chi nhánh của yêu cầu.
          </p>
        </div>
        <span className="status-badge status-warning">SERVER-ENFORCED</span>
      </section>
      <ProvisioningRequestListPanel
        description="Mặc định hiển thị yêu cầu PENDING_APPROVAL; đổi bộ lọc để xem các trạng thái khác."
        emptyMessage="Không có yêu cầu nào đang chờ duyệt trong chi nhánh."
        initialStatus="PENDING_APPROVAL"
        title="Yêu cầu chờ duyệt"
      />
    </ChannelShell>
  );
}
