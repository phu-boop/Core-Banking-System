import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { CorporateCheckerApprovalsWorkspace } from "@/components/corporate-checker-approvals-workspace";
import { redirect } from "next/navigation";

export default async function CorporateApprovalsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <InternetBankingShell
      activeHref="/corporate/approvals"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">CORPORATE APPROVALS</p>
          <h1>Duyệt lệnh doanh nghiệp</h1>
          <p>Dành cho thành viên có mandate phê duyệt — backend luôn kiểm tra nguyên tắc Maker–Checker (người tạo ≠ người duyệt).</p>
        </div>
      </header>
      <CorporateCheckerApprovalsWorkspace />
    </InternetBankingShell>
  );
}
