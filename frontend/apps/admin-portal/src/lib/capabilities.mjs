export const adminCapabilities = {
  users: {
    title: "Danh bạ và provisioning người dùng",
    status: "PARTIALLY IMPLEMENTED",
    summary: "Tra cứu hồ sơ nhân sự/người dùng và quản lý vòng đời truy cập.",
    reason: "Identity directory hiện chỉ cho phép client role core-banking-web:user-directory-reader và Party allowlist; không phải quyền Admin tổng quát. Provisioning API là private operator interface.",
    requiredBackendWork: "Định nghĩa Admin client/audience, read permission riêng, scope/allowlist vận hành và audit policy. Giữ provisioning private cho đến khi có UI/approval contract được duyệt.",
    sections: [
      {
        title: "Danh bạ",
        items: [
          "Tìm kiếm và lọc chỉ trên các trường được directory API cho phép.",
          "Hiển thị trạng thái identity và Party liên kết khi backend trả về trong scope.",
          "Không tìm kiếm toàn hệ thống bằng quyền directory hiện có.",
        ],
      },
      {
        title: "Chi tiết hồ sơ",
        items: [
          "Tách thông tin identity, Party và grant theo nguồn dữ liệu được xác thực.",
          "Ẩn dữ liệu cá nhân không cần thiết; không suy luận quyền từ vai trò UI.",
          "Chỉ trình bày dữ liệu có trong contract và được cấp quyền.",
        ],
      },
      {
        title: "Provisioning",
        items: [
          "Các thao tác tạo, khóa, mở khóa và gán quyền vẫn bị khóa.",
          "Không gọi private Identity Provisioner endpoint từ browser.",
          "Chỉ mở khi có quy trình vận hành và audit được phê duyệt.",
        ],
      },
    ],
  },
  roles: {
    title: "Quản lý roles và permissions",
    status: "BLOCKED",
    summary: "Quản trị danh mục quyền, assignment và phạm vi tài nguyên.",
    reason: "Không có public role/assignment management API. Assignment grants chỉ được thay đổi qua operator process riêng và yêu cầu kiểm soát/audit.",
    requiredBackendWork: "Thiết kế quy trình operator/approver, dual approval, audit before/after và endpoint công khai có scope/authorization; không proxy private provisioning endpoints ra browser.",
    sections: [
      {
        title: "Danh mục quyền",
        items: [
          "Nhóm quyền theo service và nghiệp vụ, kèm mô tả phạm vi.",
          "Phân biệt permission chung với resource scope cụ thể.",
          "Không tự tạo role hoặc permission từ phía frontend.",
        ],
      },
      {
        title: "Gán quyền",
        items: [
          "Chọn principal, permission và resource scope sau khi backend xác nhận.",
          "Hiển thị thay đổi trước/sau và yêu cầu lý do vận hành.",
          "Không submit khi chưa có API gán quyền được công khai và phân quyền.",
        ],
      },
      {
        title: "Phê duyệt và kiểm toán",
        items: [
          "Tách người lập yêu cầu và người duyệt theo maker-checker.",
          "Ghi nhận quyết định bất biến, người thao tác và thời điểm.",
          "Không sửa hoặc xóa lịch sử grant từ giao diện.",
        ],
      },
    ],
  },
  branches: {
    title: "Quản lý chi nhánh",
    status: "BLOCKED",
    summary: "Tra cứu danh mục chi nhánh và quản lý trạng thái khi có quyền Admin riêng.",
    reason: "Branch create yêu cầu client role branch-service:branch-catalog-admin; chưa có role mapping hay provisioning cho Admin Portal.",
    requiredBackendWork: "Provision Admin-specific authorization có audit và scope; xác minh branch catalog owner API, sau đó mới bật read/write workflow.",
    sections: [
      {
        title: "Danh mục chi nhánh",
        items: [
          "Danh sách và tra cứu theo dữ liệu branch catalog được backend cấp.",
          "Hiển thị mã, tên, trạng thái và thông tin vùng nếu API cung cấp.",
          "Không dùng branch context của Teller làm quyền quản trị.",
        ],
      },
      {
        title: "Chi tiết và vòng đời",
        items: [
          "Xem chi tiết trong scope quản trị được cấp.",
          "Tạo, cập nhật hoặc thay đổi trạng thái phải có policy và audit.",
          "Mọi thao tác ghi vẫn bị khóa trong portal này.",
        ],
      },
    ],
  },
  accounts: {
    title: "Thao tác tài khoản",
    status: "BLOCKED",
    summary: "Tra cứu và vận hành tài khoản theo quyền staff, scope tài nguyên và quy trình phê duyệt.",
    reason: "Account API đọc hiện tại là customer SELF; block/manage cần account:manage trên đúng ACCOUNT scope. Chưa có staff operation/maker-checker workflow được xác minh.",
    requiredBackendWork: "Xác định staff principal/branch assignment, scope và approval/audit policy cho từng hành động; không dùng customer list hoặc hidden navigation để cấp quyền.",
    sections: [
      {
        title: "Tra cứu tài khoản",
        items: [
          "Tìm theo định danh được phép và chỉ trong resource scope được backend xác minh.",
          "Hiển thị thông tin nhận diện đã mask, trạng thái và loại tài khoản.",
          "Không dùng customer SELF endpoint như quyền Admin.",
        ],
      },
      {
        title: "Thao tác vòng đời",
        items: [
          "Block/unblock chỉ khả dụng khi có account:manage trên đúng ACCOUNT.",
          "Xem lý do, người yêu cầu, người duyệt và trạng thái xử lý.",
          "Không thay đổi trạng thái tài khoản từ UI-only authorization.",
        ],
      },
    ],
  },
  operations: {
    title: "Giám sát vận hành",
    status: "BLOCKED",
    summary: "Theo dõi tình trạng service và sự cố trên dữ liệu vận hành đã được cấp quyền.",
    reason: "Chưa tìm thấy API health/metrics tổng hợp dành cho Admin Portal.",
    requiredBackendWork: "Cung cấp operational read API với auth, data classification, freshness và availability contract.",
    sections: [
      {
        title: "Tình trạng hệ thống",
        items: [
          "Tóm tắt tình trạng service từ API tổng hợp có xác thực.",
          "Thể hiện thời điểm cập nhật và trạng thái stale/unavailable.",
          "Không gọi trực tiếp actuator hoặc metrics endpoint nội bộ từ browser.",
        ],
      },
      {
        title: "Sự cố và cảnh báo",
        items: [
          "Danh sách sự cố, mức độ và trạng thái xử lý nếu backend cung cấp.",
          "Giữ lịch sử cập nhật và actor chịu trách nhiệm.",
          "Không hiển thị số liệu hoặc cảnh báo giả.",
        ],
      },
    ],
  },
  audit: {
    title: "Tra cứu audit",
    status: "NEEDS VERIFICATION",
    summary: "Tìm kiếm và đọc sự kiện kiểm toán theo quyền, scope và chính sách che dữ liệu.",
    reason: "Audit search API tồn tại nhưng đang dùng legacy audit_permissions/audit_grants; Admin client/scope policy và data minimization chưa được xác minh.",
    requiredBackendWork: "Chốt permission scope/filter, field redaction, retention/audit-of-audit và Admin client role/audience; chạy security tests trước khi nối BFF.",
    sections: [
      {
        title: "Tìm kiếm sự kiện",
        items: [
          "Lọc theo thời gian, actor, loại sự kiện và resource trong scope được cấp.",
          "Phân trang và giới hạn kết quả theo contract API.",
          "Không truy cập audit storage trực tiếp.",
        ],
      },
      {
        title: "Chi tiết bất biến",
        items: [
          "Trình bày dữ liệu gốc đã được redaction theo chính sách.",
          "Không cho sửa hoặc xóa bản ghi audit.",
          "Ghi nhận việc tra cứu audit nếu policy audit-of-audit yêu cầu.",
        ],
      },
    ],
  },
};

/** @typedef {{ title: string; items: string[] }} AdminCapabilitySection */
/** @typedef {{ title: string; status: string; summary: string; reason: string; requiredBackendWork: string; sections: AdminCapabilitySection[] }} AdminCapability */
