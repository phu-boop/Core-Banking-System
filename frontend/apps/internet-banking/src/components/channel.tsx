import { ChannelShell, type ChannelNavigationItem } from "@corebank/ui/channel-shell";
import { signOutAction } from "@/app/actions";
import { UnreadNotificationBadge } from "./unread-notification-badge";

const navigation: ChannelNavigationItem[] = [
  { href: "/", label: "Tổng quan", description: "Tài chính cá nhân" },
  { href: "/accounts", label: "Tài khoản", description: "Số dư đã ghi sổ", group: "Ngân hàng số" },
  { href: "/transfers/internal", label: "Chuyển tiền", description: "Chuyển khoản nội bộ", group: "Ngân hàng số" },
  { href: "/transfers/p2p", label: "Chuyển P2P", description: "Sang khách hàng khác", group: "Ngân hàng số" },
  { href: "/transfers/scheduled", label: "Chuyển định kỳ", description: "Lịch hẹn tự động", group: "Ngân hàng số" },
  { href: "/beneficiaries", label: "Thụ hưởng", description: "Danh bạ đã lưu", group: "Ngân hàng số" },
  { href: "/corporate", label: "Corporate", description: "Dịch vụ doanh nghiệp", group: "Ngân hàng số" },
  { href: "/corporate/organization", label: "Tổ chức DN", description: "Vai trò & mandates", group: "Ngân hàng số" },
  { href: "/corporate/approvals", label: "Duyệt lệnh DN", description: "Checker phê duyệt", group: "Ngân hàng số" },
  {
    href: "/notifications",
    label: "Thông báo",
    description: "Hộp thư của bạn",
    group: "Theo dõi",
    badge: <UnreadNotificationBadge />,
  },
  { href: "/transactions", label: "Lịch sử", description: "Giao dịch chuyển tiền", group: "Theo dõi" },
  { href: "/profile", label: "Hồ sơ", description: "Định danh & quyền", group: "Theo dõi" },
];

export function InternetBankingShell({
  activeHref,
  userName,
  children,
}: {
  activeHref: string;
  userName: string;
  children: React.ReactNode;
}) {
  return (
    <ChannelShell
      appName="INTERNET BANKING"
      appDescription="Dịch vụ ngân hàng số cá nhân"
      navigation={navigation}
      activeHref={activeHref}
      userName={userName}
      logout={
        <form action={signOutAction}>
          <button className="bank-button secondary" type="submit">Đăng xuất</button>
        </form>
      }
    >
      {children}
    </ChannelShell>
  );
}
