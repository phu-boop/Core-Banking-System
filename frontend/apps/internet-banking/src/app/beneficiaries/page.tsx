import { auth } from "@/auth";
import { BeneficiariesWorkspace } from "@/components/beneficiaries-workspace";
import { InternetBankingShell } from "@/components/channel";
import { redirect } from "next/navigation";

export default async function BeneficiariesPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <InternetBankingShell
      activeHref="/beneficiaries"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">BENEFICIARIES</p>
          <h1>Danh bạ người thụ hưởng</h1>
          <p>Lưu nhanh tài khoản nội bộ hoặc tham chiếu ngân hàng thụ hưởng để sao chép khi chuyển tiền.</p>
        </div>
      </header>
      <BeneficiariesWorkspace />
    </InternetBankingShell>
  );
}
