import { tellerCapabilities } from "./capabilities.mjs";

const customerAndAccountFeatures = new Set(["customers", "accounts"]);

export const tellerNavigation = [
  { href: "/", label: "Tổng quan", description: "Bàn giao dịch" },
  {
    href: "/user-provisioning",
    label: "Tạo user",
    description: "Yêu cầu mở user khách hàng",
    group: "Khách hàng & Tài khoản",
  },
  {
    href: "/accounts/open",
    label: "Mở tài khoản",
    description: "Yêu cầu mở TK khách hàng",
    group: "Khách hàng & Tài khoản",
  },
  {
    href: "/accounts/lifecycle",
    label: "Vòng đời TK",
    description: "Khóa / Mở khóa / Đóng TK",
    group: "Khách hàng & Tài khoản",
  },
  ...Object.entries(tellerCapabilities).map(([feature, capability]) => ({
    href: `/${feature}`,
    label: capability.title,
    group: customerAndAccountFeatures.has(feature)
      ? "Khách hàng & Tài khoản"
      : "Tiền mặt & Biên nhận",
  })),
];
