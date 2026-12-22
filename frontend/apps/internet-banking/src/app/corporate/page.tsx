import { BlockedFeature } from "@corebank/ui/blocked-feature";
import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { redirect } from "next/navigation";

export default async function CorporatePage() {
  const session = await auth();
  if (!session) redirect("/login");
  return (
    <InternetBankingShell activeHref="/corporate" userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}>
      <BlockedFeature
        title="Corporate Banking"
        summary="Không gian doanh nghiệp cho tài khoản tổ chức, chuyển tiền và phê duyệt theo quyền thành viên."
        backendReadiness="PARTIALLY IMPLEMENTED"
        reason="Corporate có API Membership/Mandate và Approval riêng, nhưng chưa xác minh được API khám phá tổ chức của người dùng và luồng approval-to-transfer hoàn chỉnh."
        requiredBackendWork="Bổ sung API khám phá organization/membership theo người dùng, xác minh grant và maker-checker xuyên suốt tới Transfer execution, rồi kiểm thử end-to-end trước khi mở giao diện."
        sections={[
          {
            title: "Tổ chức và quyền thành viên",
            items: [
              "Chọn tổ chức từ membership được backend xác nhận; không tự đoán từ hồ sơ cá nhân.",
              "Hiển thị vai trò, mandate và phạm vi tài khoản theo hợp đồng API.",
              "Không cho phép đổi tổ chức hoặc quyền bằng trạng thái frontend.",
            ],
          },
          {
            title: "Chuyển tiền doanh nghiệp",
            items: [
              "Khởi tạo chỉ khi Transfer hỗ trợ đầy đủ authorization theo organization và mandate.",
              "Hiển thị nội dung, người khởi tạo và trạng thái backend trước khi xác nhận.",
              "Không thay đổi hoặc gửi transfer khi flow chưa được xác minh.",
            ],
          },
          {
            title: "Hộp thư phê duyệt",
            items: [
              "Danh sách yêu cầu chờ xử lý theo organization scope do backend cấp.",
              "Quyết định approve/reject phải có maker-checker và audit trail.",
              "Lịch sử quyết định chỉ đọc, không thể chỉnh sửa từ giao diện.",
            ],
          },
        ]}
      />
    </InternetBankingShell>
  );
}
