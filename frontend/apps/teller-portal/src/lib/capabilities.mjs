export const tellerCapabilities = {
  customers: {
    title: "Tra cứu khách hàng",
    status: "NOT IMPLEMENTED",
    summary: "Tra cứu hồ sơ khách hàng trong phạm vi nhân viên và chi nhánh được cấp.",
    reason: "Chưa xác minh customer lookup API cho nhân viên, employee identity, branch assignment, resource scope và audit requirement.",
    requiredBackendWork: "Cấp staff identity và branch-scoped customer search API; định nghĩa PII minimization, audit, rate limit và security regression tests.",
    sections: [
      {
        title: "Tìm kiếm có kiểm soát",
        items: [
          "Chỉ tìm bằng tiêu chí được backend cho phép và giới hạn theo branch scope.",
          "Không trả danh sách toàn hệ thống hoặc để lộ PII không cần thiết.",
          "Có giới hạn tần suất và audit tra cứu khách hàng.",
        ],
      },
      {
        title: "Tóm tắt hồ sơ",
        items: [
          "Thông tin nhận diện tối thiểu để teller xác nhận đúng khách hàng.",
          "Hiển thị account relationships khi API cho phép và trong cùng scope.",
          "Không tự liên kết customer với employee từ dữ liệu frontend.",
        ],
      },
    ],
  },
  accounts: {
    title: "Tra cứu tài khoản",
    status: "PARTIALLY IMPLEMENTED",
    summary: "Tra cứu trạng thái tài khoản khách hàng từ quyền teller/branch được backend xác minh.",
    reason: "Account list/balance hiện dùng customer self authorization; không chứng minh teller được phép tra cứu tài khoản của khách hàng tại quầy.",
    requiredBackendWork: "Cung cấp teller account lookup contract có employee/branch/customer scope, field minimization, audit và branch authorization tests.",
    sections: [
      {
        title: "Kết quả tra cứu",
        items: [
          "Số tài khoản đã mask, loại, tiền tệ và trạng thái do Account Service trả về.",
          "Chỉ hiện tài khoản khách hàng thuộc branch scope đã được backend xác nhận.",
          "Không dùng API customer SELF như quyền teller.",
        ],
      },
      {
        title: "Số dư và quyền xem",
        items: [
          "Số dư chỉ hiển thị nếu có API teller-scoped và semantics rõ ràng.",
          "Phân biệt posted balance với available balance.",
          "Mọi truy cập tài khoản phải được ghi audit theo policy.",
        ],
      },
    ],
  },
  "cash/deposit": {
    title: "Nộp tiền mặt",
    status: "NOT IMPLEMENTED",
    summary: "Quy trình nộp tiền mặt tại quầy có branch, teller, account, xác nhận và receipt.",
    reason: "Chưa có API cash deposit/cash posting contract và receipt đã xác minh. Không gửi Ledger posting trực tiếp từ giao diện.",
    requiredBackendWork: "Thiết kế cash transaction command với teller identity, branch/account/status checks, idempotency, transactional posting, audit và receipt contract; kiểm thử chống ghi trùng.",
    sections: [
      {
        title: "Thông tin giao dịch dự kiến",
        items: [
          "Xác nhận teller, branch và tài khoản nhận tiền từ dữ liệu có thẩm quyền.",
          "Nhập số tiền, tiền tệ và nội dung tham chiếu theo contract.",
          "Kiểm tra trạng thái tài khoản trước khi cho phép tiếp tục.",
        ],
      },
      {
        title: "Xác nhận và kết quả",
        items: [
          "Có bước review trước khi gửi command.",
          "Dùng idempotency để ngăn ghi trùng; timeout không được coi là thất bại đã xác nhận.",
          "Chỉ hiển thị posted status và receipt khi backend trả về.",
        ],
      },
    ],
  },
  "cash/withdrawal": {
    title: "Rút tiền mặt",
    status: "NOT IMPLEMENTED",
    summary: "Quy trình rút tiền mặt có kiểm tra teller, branch, tài khoản, hạn mức và kết quả posting.",
    reason: "Chưa có API cash withdrawal, available-funds semantics và kiểm tra cash drawer được xác minh.",
    requiredBackendWork: "Xác định withdrawal policy, available-funds semantics, branch/teller authorization, idempotency, posting, maker-checker (nếu cần), audit và receipt trước UI.",
    sections: [
      {
        title: "Điều kiện rút tiền",
        items: [
          "Xác nhận nhân viên, chi nhánh, khách hàng và quyền tài khoản ở backend.",
          "Định nghĩa rõ available funds, hạn mức và trạng thái cash drawer.",
          "Không dùng posted balance thay cho available balance.",
        ],
      },
      {
        title: "Xử lý giao dịch",
        items: [
          "Review người nhận, tài khoản, số tiền và phí trước khi submit.",
          "Dùng idempotency, audit và maker-checker khi policy yêu cầu.",
          "Kết quả pending/posted/failed và receipt chỉ theo dữ liệu backend.",
        ],
      },
    ],
  },
  receipts: {
    title: "Biên nhận",
    status: "NEEDS VERIFICATION",
    summary: "Tra cứu và hiển thị biên nhận gắn với giao dịch đã được backend xác nhận.",
    reason: "Chưa xác minh receipt API/data contract hoặc yêu cầu lưu trữ/định dạng biên nhận.",
    requiredBackendWork: "Định nghĩa receipt generation/retrieval gắn giao dịch đã xác nhận, data retention, correction/reprint audit và privacy.",
    sections: [
      {
        title: "Tra cứu biên nhận",
        items: [
          "Tra theo mã tham chiếu backend trả về và kiểm tra quyền truy cập.",
          "Hiển thị nội dung, branch và trạng thái chính thức của giao dịch.",
          "Không tạo receipt từ form chưa được posting xác nhận.",
        ],
      },
      {
        title: "Lưu trữ và in lại",
        items: [
          "Tuân thủ retention, privacy và định dạng được nghiệp vụ phê duyệt.",
          "Sửa/in lại phải có audit trail và actor attribution.",
          "Không tạo bản ghi receipt giả trong portal.",
        ],
      },
    ],
  },
  history: {
    title: "Lịch sử giao dịch tại quầy",
    status: "NOT IMPLEMENTED",
    summary: "Xem lịch sử nghiệp vụ theo phạm vi branch/teller được backend cấp.",
    reason: "Không có transaction history API được xác minh cho teller. Ledger internal endpoints không phải API tra cứu dành cho UI.",
    requiredBackendWork: "Cung cấp query API có branch/teller/account scope, phân trang, thời gian lưu và redaction; không xây history từ endpoint nội bộ Ledger.",
    sections: [
      {
        title: "Bộ lọc và phạm vi",
        items: [
          "Lọc theo thời gian, mã tham chiếu, trạng thái và loại giao dịch nếu API hỗ trợ.",
          "Giới hạn theo teller/branch scope do backend xác minh.",
          "Phân trang có cursor hoặc page contract rõ ràng.",
        ],
      },
      {
        title: "Danh sách và chi tiết",
        items: [
          "Hiển thị số tiền, tiền tệ, tài khoản đã mask và trạng thái authoritative.",
          "Mở chi tiết bằng transaction reference do service trả về.",
          "Không xây lịch sử bằng cách gọi Ledger internal endpoint.",
        ],
      },
    ],
  },
};

/** @typedef {{ title: string; items: string[] }} TellerCapabilitySection */
/** @typedef {{ title: string; status: string; summary: string; reason: string; requiredBackendWork: string; sections: TellerCapabilitySection[] }} TellerCapability */
