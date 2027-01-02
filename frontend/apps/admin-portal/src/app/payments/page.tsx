import { ChannelShell } from "@corebank/ui/channel-shell";
import { PaymentOpsWorkspace } from "@/components/payment-ops-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function PaymentsOpsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian quản trị và kiểm soát"
      navigation={adminNavigation}
      activeHref="/payments"
      userName={session.user?.name ?? session.user?.email ?? "Quản trị viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">PAYMENT RECONCILIATION</p>
          <h1>Đối soát Payment liên ngân hàng</h1>
          <p>
            Tra cứu trạng thái payment, kích hoạt đối soát lại và ghi nhận kết quả xác minh thủ công theo phân quyền
            tối thiểu (<code>payment:outcome:record</code>).
          </p>
        </div>
      </header>
      <PaymentOpsWorkspace />
    </ChannelShell>
  );
}
