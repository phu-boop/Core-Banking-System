import { auth, signIn } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { RetailTransferForm } from "@/components/retail-transfer-form";
import { redirect } from "next/navigation";

async function signInAgain() {
  "use server";
  await signIn("keycloak", { redirectTo: "/transfers/internal" });
}

export default async function InternalTransferPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <InternetBankingShell
      activeHref="/transfers/internal"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">CHUYỂN TIỀN RETAIL</p>
          <h1>Chuyển tiền nội bộ</h1>
          <p>Chỉ chọn tài khoản VND đang hoạt động. Chuyển tiền chỉ được xác nhận khi Transfer Service trả trạng thái.</p>
        </div>
      </header>
      <RetailTransferForm signInAgainAction={signInAgain} />
    </InternetBankingShell>
  );
}
