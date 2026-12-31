import { tellerCapabilities } from "./capabilities.mjs";

export const tellerNavigation = [
  { href: "/", label: "Tổng quan", description: "Bàn giao dịch" },
  {
    href: "/user-provisioning",
    label: "Tạo user",
    description: "Yêu cầu mở user khách hàng",
  },
  {
    href: "/accounts/open",
    label: "Mở tài khoản",
    description: "Yêu cầu mở TK khách hàng",
  },
  {
    href: "/accounts/lifecycle",
    label: "Vòng đời TK",
    description: "Khóa / Mở khóa / Đóng TK",
  },
  ...Object.entries(tellerCapabilities).map(([feature, capability]) => ({
    href: `/${feature}`,
    label: capability.title,
  })),
];
