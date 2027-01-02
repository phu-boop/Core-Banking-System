import Link from "next/link";
import { auth } from "@/auth";
import { signOutAction } from "@/app/actions";
import { ChannelShell } from "@corebank/ui/channel-shell";
import { StatusBadge } from "@corebank/ui/status-badge";
import { AdminPendingKpis } from "@/components/admin-pending-kpis";
import { adminCapabilities } from "@/lib/capabilities.mjs";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function AdminHome() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={adminNavigation}
      activeHref="/"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div><p className="eyebrow">QUẢN TRỊ NGÂN HÀNG</p><h1>Năng lực quản trị</h1><p>Chỉ những công việc có API, quyền và quy trình vận hành đã xác minh mới được bật.</p></div>
      </header>
      <AdminPendingKpis />
      <div className="capability-list">
        <Link className="capability-card" href="/user-provisioning">
          <StatusBadge tone="success">WORKFLOW</StatusBadge>
          <StatusBadge>IMPLEMENTED</StatusBadge>
          <strong>Duyệt yêu cầu tạo user</strong>
          <span>Branch Manager xem danh sách và APPROVE/REJECT kèm lý do; backend kiểm tra grant và maker-checker.</span>
        </Link>
        <Link className="capability-card" href="/user-provisioning/operations">
          <StatusBadge tone="success">WORKFLOW</StatusBadge>
          <StatusBadge>IMPLEMENTED</StatusBadge>
          <strong>Vận hành IAM (apply/activate)</strong>
          <span>Operator apply yêu cầu đã duyệt và activate user; hiển thị rõ lỗi 403/409/422/503 từ backend.</span>
        </Link>
        {Object.entries(adminCapabilities).map(([feature, capability]) => (
          <Link className="capability-card" href={`/${feature}`} key={feature}>
            <StatusBadge tone={capability.status === "IMPLEMENTED" ? "success" : "warning"}>
              {capability.status === "IMPLEMENTED" ? "WORKFLOW" : "PARTIAL"}
            </StatusBadge>
            <StatusBadge>{capability.status}</StatusBadge>
            <strong>{capability.title}</strong>
            <span>{capability.summary}</span>
          </Link>
        ))}
      </div>
      <p className="muted-note" style={{ marginTop: 20 }}>
        Keycloak client, permission scopes và deployment access của Admin Portal cần được provision riêng. Giao diện này không tự cấp quyền.
      </p>
    </ChannelShell>
  );
}
