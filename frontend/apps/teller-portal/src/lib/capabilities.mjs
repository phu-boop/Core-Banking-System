export const tellerCapabilities = {
  customers: {
    title: "Tra cứu khách hàng",
    status: "IMPLEMENTED",
    summary: "Tra cứu, tạo Party mới và cập nhật hồ sơ KYC trong phạm vi chi nhánh được cấp.",
    reason: "Đã nối party-service qua BFF /api/customers (lookup, tạo mới, cập nhật KYC có optimistic locking version).",
    requiredBackendWork: "Cần cấu hình PARTY_SERVICE_BASE_URL và cấp quyền party/branch scope trên Keycloak khi chạy live.",
    sections: [
      {
        title: "Tìm kiếm có kiểm soát",
        items: [
          "Tìm theo loại Party, trạng thái và từ khóa trong phạm vi backend cho phép.",
          "Sao chép Party UUID và chuyển nhanh sang Mở tài khoản / Liên kết user / Vòng đời TK.",
          "Không trả danh sách toàn hệ thống ngoài scope được cấp.",
        ],
      },
      {
        title: "Hồ sơ & KYC",
        items: [
          "Tạo Party mới (INDIVIDUAL / ORGANIZATION) qua POST /v1/customers.",
          "Cập nhật KYC inline dùng optimistic locking version qua PATCH /v1/customers/{partyId}.",
          "Mọi thay đổi được ghi audit phía backend.",
        ],
      },
    ],
  },
  accounts: {
    title: "Tra cứu tài khoản",
    status: "IMPLEMENTED",
    summary: "Tra cứu tài khoản khách hàng theo phạm vi chi nhánh qua account-service.",
    reason: "Đã nối GET /v1/staff/accounts (branch-scoped, masked số tài khoản) qua BFF /api/staff/accounts.",
    requiredBackendWork: "Tái sử dụng grant account-opening / account-lifecycle; cần ACCOUNT_API_BASE_URL khi chạy live.",
    sections: [
      {
        title: "Kết quả tra cứu",
        items: [
          "Số tài khoản đã mask (****XXXX), loại, tiền tệ và trạng thái do Account Service trả về.",
          "Chỉ hiển thị tài khoản thuộc branch scope được backend xác nhận.",
          "Không dùng API customer SELF như quyền nhân viên.",
        ],
      },
      {
        title: "Quyền xem và audit",
        items: [
          "Mọi truy cập được backend kiểm tra grant theo chi nhánh.",
          "Không hiển thị thông tin nhạy cảm chưa được contract cho phép.",
          "Chuyển tiếp sang Mở tài khoản hoặc Vòng đời tài khoản khi cần thao tác.",
        ],
      },
    ],
  },
  "cash/deposit": {
    title: "Nộp tiền mặt",
    status: "IMPLEMENTED",
    summary: "Quy trình nộp tiền mặt tại quầy có branch, teller, account, xác nhận và biên nhận.",
    reason: "Đã nối cash-service qua BFF nộp tiền mặt, có idempotency key và tích hợp hạch toán Ledger.",
    requiredBackendWork: "Cần điền 3 secret còn trống trong services/cash-service/.env và đồng bộ realm Keycloak khi test live.",
    sections: [
      {
        title: "Thông tin giao dịch",
        items: [
          "Branch scope được inject từ BFF, không nhận branchId từ trình duyệt.",
          "Nhập tài khoản, số tiền VND và nội dung tham chiếu theo contract.",
          "Kiểm tra trạng thái tài khoản phía backend trước khi posting.",
        ],
      },
      {
        title: "Xác nhận và kết quả",
        items: [
          "Có bước review trước khi gửi command kèm Idempotency-Key.",
          "Timeout không được coi là thất bại đã xác nhận.",
          "Chỉ hiển thị trạng thái đã posting và biên nhận khi backend xác nhận.",
        ],
      },
    ],
  },
  "cash/withdrawal": {
    title: "Rút tiền mặt",
    status: "IMPLEMENTED",
    summary: "Quy trình rút tiền mặt có kiểm tra quyền, hạn mức phê duyệt maker-checker và biên nhận.",
    reason: "Đã nối cash-service qua BFF rút tiền mặt, tự động chuyển duyệt khi vượt ngưỡng chính sách.",
    requiredBackendWork: "Cần cấu hình services/cash-service/.env và quyền cash trên Keycloak khi test live.",
    sections: [
      {
        title: "Điều kiện rút tiền",
        items: [
          "Xác nhận nhân viên, chi nhánh, tài khoản và số dư khả dụng ở backend.",
          "Kiểm tra trạng thái quỹ tiền mặt tại /cash/drawer.",
          "Không dùng posted balance thay cho available balance.",
        ],
      },
      {
        title: "Xử lý giao dịch",
        items: [
          "Review thông tin trước khi submit kèm Idempotency-Key.",
          "Giao dịch lớn đi qua luồng phê duyệt maker-checker trên Admin Portal.",
          "Trạng thái pending/posted/failed và biên nhận do backend quyết định.",
        ],
      },
    ],
  },
  receipts: {
    title: "Biên nhận",
    status: "IMPLEMENTED",
    summary: "Tra cứu và hiển thị biên nhận gắn với giao dịch tiền mặt đã được backend xác nhận.",
    reason: "Đã nối BFF biên nhận tiền mặt với cash-service.",
    requiredBackendWork: "Cần đảm bảo cash-service chạy và cấu hình CASH_SERVICE_BASE_URL khi test live.",
    sections: [
      {
        title: "Tra cứu biên nhận",
        items: [
          "Tra theo mã giao dịch / tham chiếu backend trả về.",
          "Hiển thị chi nhánh, số tiền và trạng thái chính thức của giao dịch.",
          "Không tạo biên nhận giả từ phía trình duyệt.",
        ],
      },
      {
        title: "Lưu trữ và kiểm toán",
        items: [
          "Tuân thủ định dạng và phân quyền do backend trả về.",
          "Không sửa trực tiếp nội dung biên nhận đã phát hành.",
          "Mọi truy vấn theo dõi qua correlation ID.",
        ],
      },
    ],
  },
  history: {
    title: "Lịch sử giao dịch tại quầy",
    status: "IMPLEMENTED",
    summary: "Xem lịch sử giao dịch tiền mặt theo phạm vi chi nhánh và xem audit trail chi tiết.",
    reason: "Đã nối cash-service qua BFF lịch sử tiền mặt và endpoint GET /v1/cash/transactions/{id}/audit.",
    requiredBackendWork: "Cần đảm bảo cash-service chạy và tài khoản có quyền cash theo chi nhánh khi test live.",
    sections: [
      {
        title: "Bộ lọc và phạm vi",
        items: [
          "Giới hạn theo branch scope do BFF và backend xác minh.",
          "Phân trang và lọc theo trạng thái / loại giao dịch.",
          "Không gọi Ledger internal endpoint trực tiếp từ giao diện.",
        ],
      },
      {
        title: "Chi tiết và audit trail",
        items: [
          "Hiển thị số tiền, tiền tệ, tài khoản đã mask và trạng thái authoritative.",
          "Mở timeline audit inline cho từng giao dịch tiền mặt.",
          "Lưu vết correlation ID cho từng yêu cầu.",
        ],
      },
    ],
  },
};

/** @typedef {{ title: string; items: string[] }} TellerCapabilitySection */
/** @typedef {{ title: string; status: string; summary: string; reason: string; requiredBackendWork: string; sections: TellerCapabilitySection[] }} TellerCapability */
