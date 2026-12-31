import Link from "next/link";
import { auth } from "@/auth";
import { signOutAction } from "@/app/actions";
import { ChannelShell } from "@corebank/ui/channel-shell";
import { StatusBadge } from "@corebank/ui/status-badge";
import { tellerCapabilities } from "@/lib/capabilities.mjs";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function TellerHome() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian giao dịch tại quầy"
      navigation={tellerNavigation}
      activeHref="/"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div><p className="eyebrow">GIAO DỊCH TẠI QUẦY</p><h1>Bàn giao dịch</h1><p>Các luồng cần branch assignment và backend authorization được xác minh trước khi bật.</p></div>
      </header>
      <section className="branch-context" aria-labelledby="branch-context-title">
        <div>
          <strong id="branch-context-title">Ngữ cảnh chi nhánh</strong>
          <p>Chưa có employee-to-branch assignment contract để xác nhận quầy hoặc chi nhánh của phiên này.</p>
        </div>
        <StatusBadge tone="warning">NEEDS VERIFICATION</StatusBadge>
      </section>
      <div className="workflow-list">
        <Link className="workflow-card" href="/user-provisioning">
          <StatusBadge tone="success">WORKFLOW</StatusBadge>
          <StatusBadge>PHASE 3</StatusBadge>
          <strong>Tạo yêu cầu user</strong>
          <span>Gửi yêu cầu tạo user khách hàng và theo dõi trạng thái theo chi nhánh được cấu hình ở BFF.</span>
        </Link>
        {Object.entries(tellerCapabilities).map(([feature, capability]) => (
          <Link className="workflow-card" href={`/${feature}`} key={feature}>
            <StatusBadge tone="warning">BLOCKED</StatusBadge>
            <StatusBadge>{capability.status}</StatusBadge>
            <strong>{capability.title}</strong>
            <span>{capability.summary}</span>
          </Link>
        ))}
      </div>
    </ChannelShell>
  );
}
