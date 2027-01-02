import Link from "next/link";
import { auth } from "@/auth";
import { signOutAction } from "@/app/actions";
import { ChannelShell } from "@corebank/ui/channel-shell";
import { StatusBadge } from "@corebank/ui/status-badge";
import { TellerPendingKpis } from "@/components/teller-pending-kpis";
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
        <div><p className="eyebrow">GIAO DỊCH TẠI QUẦY</p><h1>Bàn giao dịch</h1><p>Các luồng giao dịch và tra cứu tại quầy; backend luôn xác thực branch scope và phân quyền.</p></div>
      </header>
      <section className="branch-context" aria-labelledby="branch-context-title">
        <div>
          <strong id="branch-context-title">Ngữ cảnh chi nhánh</strong>
          <p>Branch scope được BFF inject từ cấu hình server và được backend kiểm tra trên từng yêu cầu.</p>
        </div>
        <StatusBadge tone="success">SCOPED BY BFF</StatusBadge>
      </section>
      <TellerPendingKpis />
      <div className="workflow-list">
        <Link className="workflow-card" href="/user-provisioning">
          <StatusBadge tone="success">WORKFLOW</StatusBadge>
          <StatusBadge>IMPLEMENTED</StatusBadge>
          <strong>Tạo yêu cầu user</strong>
          <span>Gửi yêu cầu tạo user khách hàng và theo dõi trạng thái theo chi nhánh được cấu hình ở BFF.</span>
        </Link>
        {Object.entries(tellerCapabilities).map(([feature, capability]) => (
          <Link className="workflow-card" href={`/${feature}`} key={feature}>
            <StatusBadge tone={capability.status === "IMPLEMENTED" ? "success" : "warning"}>
              {capability.status === "IMPLEMENTED" ? "WORKFLOW" : "PARTIAL"}
            </StatusBadge>
            <StatusBadge>{capability.status}</StatusBadge>
            <strong>{capability.title}</strong>
            <span>{capability.summary}</span>
          </Link>
        ))}
      </div>
    </ChannelShell>
  );
}
