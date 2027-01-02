import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { CorporateTransferWorkspace } from "@/components/corporate-transfer-workspace";
import { redirect } from "next/navigation";

export default async function CorporatePage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <InternetBankingShell activeHref="/corporate" userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}>
      <header className="page-heading">
        <div>
          <p className="eyebrow">CORPORATE &amp; INTERBANK</p>
          <h1>Chuyển khoản doanh nghiệp &amp; liên ngân hàng</h1>
          <p>
            Khởi tạo lệnh có kiểm soát phê duyệt tổ chức, hỗ trợ làm mới trạng thái phê duyệt và thanh toán liên ngân hàng
            (an toàn với kết quả chưa xác định <code>UNRESOLVED_INTERBANK</code>).
          </p>
        </div>
      </header>
      <CorporateTransferWorkspace />
    </InternetBankingShell>
  );
}
