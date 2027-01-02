import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { SelfOpenAccountForm } from "@/components/self-open-account-form";
import { redirect } from "next/navigation";

export default async function SelfOpenAccountPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <InternetBankingShell
      activeHref="/accounts"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">ACCOUNT OPENING</p>
          <h1>Mở thêm tài khoản thanh toán</h1>
          <p>Khởi tạo nhanh tài khoản thanh toán VND thuộc hồ sơ của bạn.</p>
        </div>
      </header>
      <SelfOpenAccountForm />
    </InternetBankingShell>
  );
}
