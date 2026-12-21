import Link from "next/link";
import { Icon } from "@/components/icon";
import { NotificationUnreadBadge } from "@/components/notification-unread-badge";
import { navigation } from "@/lib/navigation.mjs";

export function WorkspaceSidebar({ activeHref }: { activeHref: string }) {
  return (
    <aside className="sidebar" aria-label="Thanh điều hướng">
      <Link className="brand" href="/" aria-label="Core Banking, trang tổng quan">
        <span className="brand-mark" aria-hidden="true">
          <span />
          <span />
          <span />
        </span>
        <span className="brand-copy">
          <strong>Core Banking</strong>
          <small>OPERATIONS WORKSPACE</small>
        </span>
      </Link>

      <div className="sidebar-context">
        <span className="context-indicator" aria-hidden="true" />
        <div>
          <span className="context-label">Không gian làm việc</span>
          <strong>Vận hành ngân hàng</strong>
        </div>
      </div>

      <nav className="primary-navigation" aria-label="Điều hướng chính">
        <p className="nav-section-label">NGHIỆP VỤ</p>
        <ul className="nav-list">
          {navigation.map((item) => (
            <li key={item.label}>
              {item.href ? (
                <Link
                  className={item.href === activeHref ? "nav-item nav-item-active" : "nav-item"}
                  href={item.href}
                  aria-current={item.href === activeHref ? "page" : undefined}
                >
                  <Icon name={item.icon} />
                  <span>{item.label}</span>
                  {item.href === "/notifications" ? <NotificationUnreadBadge /> : null}
                </Link>
              ) : (
                <span className="nav-item nav-item-disabled" aria-disabled="true">
                  <Icon name={item.icon} />
                  <span>{item.label}</span>
                  <span className="nav-coming-soon">Sắp có</span>
                </span>
              )}
            </li>
          ))}
        </ul>
      </nav>

      <div className="sidebar-footer">
        <span className="sidebar-footer-icon">
          <Icon name="shield" size={17} />
        </span>
        <p>
          <strong>An toàn là ưu tiên</strong>
          <span>Dữ liệu chỉ hiển thị theo quyền được cấp</span>
        </p>
      </div>
    </aside>
  );
}
