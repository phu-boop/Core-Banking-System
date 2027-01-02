export const adminCapabilities = {
  users: {
    title: "Danh bạ và provisioning người dùng",
    status: "IMPLEMENTED",
    summary: "Tra cứu danh bạ người dùng qua identity-service và phối hợp luồng provisioning maker-checker.",
    reason: "Đã nối GET /v1/identity/admin/users (identity-admin-directory-reader) qua BFF /api/users.",
    requiredBackendWork: "Đồng bộ client identity-service và role identity-admin-directory-reader lên Keycloak khi chạy live.",
    sections: [
      {
        title: "Danh bạ",
        items: [
          "Tìm kiếm và phân trang trên các trường do directory API trả về.",
          "Hiển thị trạng thái identity và Party liên kết.",
          "Không truy xuất dữ liệu ngoài quyền identity-admin-directory-reader.",
        ],
      },
      {
        title: "Provisioning",
        items: [
          "Duyệt yêu cầu tại /user-provisioning và thực thi tại /user-provisioning/operations.",
          "Không gọi private Identity Provisioner endpoint trực tiếp từ browser.",
          "Tuân thủ maker-checker và kiểm tra payloadHash ở backend.",
        ],
      },
    ],
  },
  roles: {
    title: "Quản lý roles và permissions",
    status: "IMPLEMENTED",
    summary: "Xem danh mục role versions, assignments và thực hiện gán quyền qua luồng maker-checker.",
    reason: "Đã nối GET /internal/v1/provisioning/{role-versions,assignments,requests} và workflow dry-run/submit/approve/apply qua BFF /api/roles/**.",
    requiredBackendWork: "Cần IDENTITY_PROVISIONER_API_BASE_URL và quyền operator/approver trên Keycloak khi chạy live.",
    sections: [
      {
        title: "Danh mục & assignments",
        items: [
          "Hiển thị role versions đã xuất bản và danh sách assignment đang hiệu lực.",
          "Không tự tạo role hoặc permission từ phía frontend.",
          "Mọi kiểm tra scope và tính bất biến do backend đảm nhiệm.",
        ],
      },
      {
        title: "Phê duyệt và kiểm toán",
        items: [
          "Dry-run trước khi gửi yêu cầu gán/thu hồi quyền.",
          "Tách người lập yêu cầu và người duyệt theo maker-checker.",
          "Kiểm tra payloadHash khi approve/apply.",
        ],
      },
    ],
  },
  branches: {
    title: "Quản lý chi nhánh",
    status: "IMPLEMENTED",
    summary: "Tra cứu, tạo mới và cập nhật tên/trạng thái chi nhánh qua branch-service.",
    reason: "Đã nối BFF /api/branches (GET/POST) và /api/branches/[branchId] (PATCH) kèm migration V2__grant_branch_update.sql.",
    requiredBackendWork: "Cần quyền branch-catalog-admin và BRANCH_SERVICE_BASE_URL khi chạy live.",
    sections: [
      {
        title: "Danh mục chi nhánh",
        items: [
          "Hiển thị mã, tên và trạng thái chi nhánh từ branch-service.",
          "Không dùng branch context của Teller thay cho quyền quản trị.",
          "Mọi truy vấn được xác thực phía server.",
        ],
      },
      {
        title: "Vòng đời chi nhánh",
        items: [
          "Tạo mới và cập nhật tên/trạng thái chi nhánh có audit trail.",
          "Backend kiểm tra quyền trên từng lệnh ghi.",
          "Lưu vết correlation ID cho mọi thay đổi.",
        ],
      },
    ],
  },
  accounts: {
    title: "Thao tác tài khoản",
    status: "IMPLEMENTED",
    summary: "Tra cứu tài khoản nhân viên theo chi nhánh và phối hợp duyệt mở/vòng đời tài khoản.",
    reason: "Đã nối GET /v1/staff/accounts (branch-scoped, masked) qua BFF /api/staff/accounts; luồng duyệt nằm ở /accounts/approvals và /accounts/lifecycle-approvals.",
    requiredBackendWork: "Cần ACCOUNT_API_BASE_URL và grant account-opening / account-lifecycle tương ứng khi chạy live.",
    sections: [
      {
        title: "Tra cứu tài khoản",
        items: [
          "Hiển thị số tài khoản đã mask (****XXXX), loại, tiền tệ và trạng thái.",
          "Giới hạn trong phạm vi chi nhánh và grant được backend xác minh.",
          "Không dùng customer SELF endpoint như quyền Admin.",
        ],
      },
      {
        title: "Thao tác vòng đời",
        items: [
          "Phê duyệt mở tài khoản tại /accounts/approvals.",
          "Phê duyệt khóa/mở/đóng tài khoản tại /accounts/lifecycle-approvals.",
          "Backend luôn thực thi kiểm soát SoD và audit.",
        ],
      },
    ],
  },
  operations: {
    title: "Giám sát vận hành",
    status: "PARTIALLY IMPLEMENTED",
    summary: "Giám sát tình trạng health của toàn bộ 13 microservices qua BFF server-side.",
    reason: "Đã nối BFF /api/operations/health probe /actuator/health (timeout 2.5s, không lộ URL nội bộ). Phần outbox backlog/replay thuộc Phase 8.",
    requiredBackendWork: "Hoàn thiện API outbox backlog/dead-letter và replay trong Phase 8.",
    sections: [
      {
        title: "Tình trạng hệ thống",
        items: [
          "Probe trạng thái 13 microservices ở phía server và hiển thị UP/DOWN.",
          "Không gọi trực tiếp actuator hoặc metrics endpoint nội bộ từ trình duyệt.",
          "Không lộ URL nội bộ hoặc thông tin cấu hình nhạy cảm.",
        ],
      },
      {
        title: "Outbox & replay (Phase 8)",
        items: [
          "Theo dõi backlog và dead-letter outbox sẽ nối khi Phase 8 hoàn tất.",
          "Yêu cầu phân quyền và audit riêng cho thao tác replay.",
          "Không hiển thị số liệu giả trên giao diện.",
        ],
      },
    ],
  },
  audit: {
    title: "Tra cứu audit",
    status: "IMPLEMENTED",
    summary: "Tìm kiếm và đọc sự kiện kiểm toán qua audit-service theo quyền được cấp.",
    reason: "Đã nối trang /audit và BFF tra cứu bản ghi audit có lọc theo tiêu chí.",
    requiredBackendWork: "Đảm bảo AUDIT_SERVICE_BASE_URL và cấu hình quyền audit trên Keycloak khi chạy live.",
    sections: [
      {
        title: "Tìm kiếm sự kiện",
        items: [
          "Lọc theo thời gian, actor, loại sự kiện và resource trong scope được cấp.",
          "Phân trang kết quả theo contract API.",
          "Không truy cập audit storage trực tiếp.",
        ],
      },
      {
        title: "Chi tiết bất biến",
        items: [
          "Hiển thị dữ liệu đã được backend redaction theo chính sách.",
          "Không cho sửa hoặc xóa bản ghi audit.",
          "Ghi nhận correlation ID cho mọi truy vấn.",
        ],
      },
    ],
  },
};

/** @typedef {{ title: string; items: string[] }} AdminCapabilitySection */
/** @typedef {{ title: string; status: string; summary: string; reason: string; requiredBackendWork: string; sections: AdminCapabilitySection[] }} AdminCapability */
