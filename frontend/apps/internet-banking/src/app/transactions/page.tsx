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
        title="Lịch sử giao dịch"
        summary="Tra cứu hoạt động tài khoản bằng dữ liệu lịch sử do service sở hữu giao dịch cung cấp."
        backendReadiness="NOT IMPLEMENTED"
        reason="Chưa có API lịch sử giao dịch dành cho khách hàng được xác minh. Ledger chỉ cung cấp endpoint nội bộ cho các dịch vụ ngân hàng."
        requiredBackendWork="Tạo API lịch sử giao dịch thuộc service sở hữu giao dịch, có lọc theo chủ tài khoản, phân trang, trạng thái và hợp đồng bảo mật; không truy vấn Ledger trực tiếp từ trình duyệt."
        sections={[
          {
            title: "Bộ lọc tra cứu",
            items: [
              "Chọn tài khoản thuộc hồ sơ đã được backend xác thực.",
              "Lọc theo khoảng thời gian, loại giao dịch và trạng thái khi API hỗ trợ.",
              "Không gửi truy vấn tới Ledger internal endpoints.",
            ],
          },
          {
            title: "Danh sách giao dịch",
            items: [
              "Ngày giờ, mô tả, số tiền ghi nợ/ghi có, tiền tệ và trạng thái do backend trả về.",
              "Phân trang và giữ nguyên phạm vi sở hữu tài khoản.",
              "Ẩn số tài khoản và thông tin định danh không cần thiết.",
            ],
          },
          {
            title: "Chi tiết giao dịch",
            items: [
              "Mã tham chiếu và trạng thái chỉ hiển thị nếu API lịch sử cung cấp.",
              "Không suy diễn giao dịch từ số dư hoặc dữ liệu Ledger không được phép.",
            ],
          },
        ]}
      />
    </InternetBankingShell>
  );
}
