export const adminCapabilities = {
  users: {
    title: "Danh bạ và provisioning người dùng",
    status: "PARTIALLY IMPLEMENTED",
    summary: "Identity có lookup giới hạn; không phải provisioning tổng quát.",
    reason: "Identity directory chỉ cho client role core-banking-web:user-directory-reader và Party allowlist; đây không phải quyền Admin tổng quát. Provisioning API là private operator interface.",
    requiredBackendWork: "Định nghĩa Admin client/audience và read permission riêng, scope/allowlist vận hành, audit policy; giữ provisioning private cho đến khi có UI/approval contract được duyệt.",
  },
  roles: {
    title: "Quản lý roles và permissions",
    status: "BLOCKED",
    summary: "Provisioning thuộc operator workflow riêng, không dùng browser API.",
    reason: "Không có public role/assignment management API. Assignment grants chỉ được thay đổi qua operator process riêng và yêu cầu kiểm soát/audit.",
    requiredBackendWork: "Thiết kế quy trình operator/approver, dual approval, audit before/after, endpoint công khai có scope và authorization; không proxy private provisioning endpoints ra browser.",
  },
  branches: {
    title: "Quản lý chi nhánh",
    status: "BLOCKED",
    summary: "Chưa có quyền catalog dành cho Admin Portal.",
    reason: "Branch create yêu cầu client role branch-service:branch-catalog-admin; chưa có role mapping hay provisioning cho Admin Portal.",
    requiredBackendWork: "Provision Admin-specific authorization có audit và scope, xác minh branch catalog owner API, sau đó mới bật read/write workflow.",
  },
  accounts: {
    title: "Thao tác tài khoản",
    status: "BLOCKED",
    summary: "Chưa xác minh staff scope/maker-checker.",
    reason: "Account API đọc hiện tại là customer SELF; block/manage cần account:manage trên đúng ACCOUNT scope. Chưa có staff operation/maker-checker workflow được xác minh.",
    requiredBackendWork: "Xác định staff principal/branch assignment, scope và approval/audit policy cho từng hành động; không dùng customer list hoặc hidden navigation để cấp quyền.",
  },
  operations: {
    title: "Giám sát vận hành",
    status: "BLOCKED",
    summary: "Chưa có API tổng hợp tình trạng dịch vụ.",
    reason: "Chưa tìm thấy API health/metrics tổng hợp dành cho Admin Portal.",
    requiredBackendWork: "Cung cấp operational read API với auth, data classification, freshness và availability contract.",
  },
  audit: {
    title: "Tra cứu audit",
    status: "NEEDS VERIFICATION",
    summary: "Cần xác minh Admin permission và scope.",
    reason: "Audit search API tồn tại nhưng đang dùng legacy audit_permissions/audit_grants; Admin client/scope policy và data minimization chưa được xác minh.",
    requiredBackendWork: "Chốt permission scope/filter, field redaction, retention/audit-of-audit, Admin client role/audience; chạy security tests trước khi nối BFF.",
  },
};

/** @typedef {{ title: string; status: string; summary: string; reason: string; requiredBackendWork: string }} AdminCapability */
