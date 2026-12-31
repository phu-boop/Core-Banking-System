import { ChannelShell } from "@corebank/ui/channel-shell";
import { OperationsWorkspace } from "@/components/operations-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function UserProvisioningOperationsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={adminNavigation}
      activeHref="/user-provisioning/operations"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">USER PROVISIONING — IAM OPERATIONS</p>
          <h1>Vận hành apply / activate</h1>
          <p>
            IAM operator mở yêu cầu đã duyệt để apply (tạo Party/Keycloak user/mapping) và activate user. Mọi lỗi
            403/409/422/503 được hiển thị kèm mã lỗi từ backend.
          </p>
        </div>
      </header>
      <section className="branch-context" aria-labelledby="ops-branch-title">
        <div>
          <strong id="ops-branch-title">Quyền vận hành</strong>
          <p>
            Thao tác apply/activate cần Keycloak client role <code>operator</code>, Identity mapping active và tuân thủ
            separation of duties (operator khác người tạo/người duyệt). Backend quyết định quyền cuối cùng.
          </p>
        </div>
        <span className="status-badge status-warning">SERVER-ENFORCED</span>
      </section>
      <OperationsWorkspace />
    </ChannelShell>
  );
}
