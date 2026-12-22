import Link from "next/link";
import { auth } from "@/auth";
import { signOutAction } from "@/app/actions";
import { ChannelShell } from "@corebank/ui/channel-shell";
import { StatusBadge } from "@corebank/ui/status-badge";
import { adminCapabilities } from "@/lib/capabilities.mjs";
import { redirect } from "next/navigation";

const navigation = [
  { href: "/", label: "Tổng quan", description: "Năng lực vận hành" },
  { href: "/users", label: "Người dùng", description: "Directory và provisioning" },
  { href: "/roles", label: "Roles & permissions", description: "Identity assignments" },
  { href: "/branches", label: "Chi nhánh", description: "Danh mục và quyền" },
  { href: "/accounts", label: "Tài khoản", description: "Thao tác account" },
  { href: "/operations", label: "Giám sát", description: "Tình trạng hệ thống" },
  { href: "/audit", label: "Audit", description: "Tra cứu bản ghi" },
];

export default async function AdminHome() {
  const session = await auth();
  if (!session) redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={navigation}
      activeHref="/"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div><p className="eyebrow">QUẢN TRỊ NGÂN HÀNG</p><h1>Năng lực quản trị</h1><p>Chỉ những công việc có API, quyền và quy trình vận hành đã xác minh mới được bật.</p></div>
      </header>
      <div className="capability-list">
        {Object.entries(adminCapabilities).map(([feature, capability]) => (
          <Link className="capability-card" href={`/${feature}`} key={feature}>
            <StatusBadge tone="warning">BLOCKED</StatusBadge>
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
