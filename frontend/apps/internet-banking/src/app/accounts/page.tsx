import { auth } from "@/auth";
import { AccountDirectory } from "@/components/account-directory";
import { InternetBankingShell } from "@/components/channel";
import { redirect } from "next/navigation";

export default async function AccountsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <InternetBankingShell
      activeHref="/accounts"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">TÀI KHOẢN CỦA BẠN</p>
          <h1>Tài khoản</h1>
          <p>Danh sách do Account Service cấp quyền. Số dư là số dư đã ghi sổ từ Ledger.</p>
        </div>
      </header>
      <AccountDirectory />
    </InternetBankingShell>
  );
}
