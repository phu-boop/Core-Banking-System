import Link from "next/link";
import type { ReactNode } from "react";

export type ChannelNavigationItem = {
  href: string;
  label: string;
  description?: string;
  badge?: ReactNode;
};

export function ChannelShell({
  appName,
  appDescription,
  navigation,
  activeHref,
  userName,
  logout,
  children,
}: {
  appName: string;
  appDescription: string;
  navigation: ChannelNavigationItem[];
  activeHref: string;
  userName: string;
  logout: ReactNode;
  children: ReactNode;
}) {
  return (
    <div className="channel-shell">
      <aside className="channel-sidebar" aria-label="Điều hướng ứng dụng">
        <Link className="channel-brand" href="/">
          <span className="channel-brand-mark" aria-hidden="true">CB</span>
          <span>
            <strong>Core Banking</strong>
            <small>{appName}</small>
          </span>
        </Link>
        <p className="channel-context">{appDescription}</p>
        <nav aria-label="Điều hướng chính">
          <ul className="channel-navigation">
            {navigation.map((item) => (
              <li key={item.href}>
                <Link
                  aria-current={activeHref === item.href ? "page" : undefined}
                  className={activeHref === item.href ? "channel-nav-link is-active" : "channel-nav-link"}
                  href={item.href}
                >
                  <span>{item.label}</span>
                  {item.description ? <small>{item.description}</small> : null}
                  {item.badge}
                </Link>
              </li>
            ))}
          </ul>
        </nav>
        <p className="channel-security-note">
          Dịch vụ ngân hàng xác thực quyền truy cập trên từng tài nguyên.
        </p>
      </aside>
      <div className="channel-main">
        <header className="channel-topbar">
          <span className="channel-topbar-title">{appName}</span>
          <div className="channel-user">
            <span title={userName}>{userName}</span>
            {logout}
          </div>
        </header>
        <main className="channel-content">{children}</main>
      </div>
    </div>
  );
}
