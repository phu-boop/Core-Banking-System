import Link from "next/link";
import { auth } from "@/auth";
import { signOutAction } from "@/app/actions";
import { ChannelShell } from "@corebank/ui/channel-shell";
import { StatusBadge } from "@corebank/ui/status-badge";
import { tellerCapabilities } from "@/lib/capabilities.mjs";
import { redirect } from "next/navigation";

const navigation = [
  { href: "/", label: "Tổng quan", description: "Bàn giao dịch" },
  { href: "/customers", label: "Tra cứu khách hàng" },
  { href: "/accounts", label: "Tra cứu tài khoản" },
  { href: "/cash/deposit", label: "Nộp tiền mặt" },
  { href: "/cash/withdrawal", label: "Rút tiền mặt" },
  { href: "/receipts", label: "Biên nhận" },
  { href: "/history", label: "Lịch sử giao dịch" },
];

export default async function TellerHome() {
  const session = await auth();
  if (!session) redirect("/login");
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian giao dịch tại quầy"
      navigation={navigation}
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
