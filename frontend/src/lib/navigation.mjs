export const navigation = Object.freeze([
  { label: "Tổng quan", icon: "overview", href: "/" },
  { label: "Quản lý người dùng", icon: "customers", href: "/admin/users" },
  { label: "Khách hàng", icon: "customers", available: false },
  { label: "Tài khoản", icon: "accounts", href: "/accounts" },
  { label: "Giao dịch", icon: "transfers", href: "/transfers/internal" },
  { label: "Thông báo", icon: "notifications", href: "/notifications" },
  { label: "Phê duyệt", icon: "approvals", available: false },
  { label: "Báo cáo & kiểm toán", icon: "reports", available: false },
]);
