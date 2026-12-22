import { BlockedFeature } from "@corebank/ui/blocked-feature";
import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { redirect } from "next/navigation";

export default async function TransactionsPage() {
  const session = await auth();
  if (!session) redirect("/login");
  return (
    <InternetBankingShell activeHref="/transactions" userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}>
      <BlockedFeature
        title="Lịch sử giao dịch chưa khả dụng"
        reason="Hiện chưa có API lịch sử giao dịch khách hàng được xác thực và phân quyền. Ledger chỉ cung cấp endpoint nội bộ cho dịch vụ ngân hàng."
        requiredBackendWork="Tạo API lịch sử giao dịch thuộc service sở hữu giao dịch, có lọc theo chủ tài khoản, phân trang, trạng thái và hợp đồng bảo mật; không truy vấn Ledger trực tiếp từ trình duyệt."
      />
    </InternetBankingShell>
  );
}
