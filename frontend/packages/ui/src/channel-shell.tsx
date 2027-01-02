"use client";

import Link from "next/link";
import { useEffect, useMemo, useState, useSyncExternalStore, type ReactNode } from "react";
import { StaffUnreadBadge } from "./staff-unread-badge";

export type ChannelNavigationItem = {
  href: string;
  label: string;
  description?: string;
  group?: string;
  badge?: ReactNode;
};

type NavGroup = {
  name: string | null;
  items: ChannelNavigationItem[];
};

const SIDEBAR_STORAGE_KEY = "corebank.sidebar.collapsed";
const SIDEBAR_EVENT = "corebank:sidebar-change";

function subscribeSidebar(callback: () => void) {
  window.addEventListener("storage", callback);
  window.addEventListener(SIDEBAR_EVENT, callback);
  return () => {
    window.removeEventListener("storage", callback);
    window.removeEventListener(SIDEBAR_EVENT, callback);
  };
}

function readSidebarSnapshot() {
  try {
    return window.localStorage.getItem(SIDEBAR_STORAGE_KEY) === "1";
  } catch {
    return false;
  }
}

function writeSidebarCollapsed(collapsed: boolean) {
  try {
    window.localStorage.setItem(SIDEBAR_STORAGE_KEY, collapsed ? "1" : "0");
  } catch {
    // Ignore storage quota/privacy mode errors
  }
  window.dispatchEvent(new Event(SIDEBAR_EVENT));
}

function groupNavigation(navigation: ChannelNavigationItem[]): NavGroup[] {
  const groups: NavGroup[] = [];
  for (const item of navigation) {
    const groupName = item.group ?? null;
    const existing = groups.find((entry) => entry.name === groupName);
    if (existing) {
      existing.items.push(item);
    } else {
      groups.push({ name: groupName, items: [item] });
    }
  }
  return groups;
}

function shortMonogram(label: string) {
  const words = label
    .replace(/[^\p{L}\p{N}\s]/gu, "")
    .trim()
    .split(/\s+/)
    .filter(Boolean);
  if (words.length === 0) return "•";
  if (words.length === 1) return words[0].slice(0, 2).toUpperCase();
  return (words[0][0] + words[1][0]).toUpperCase();
}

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
  const desktopCollapsed = useSyncExternalStore(subscribeSidebar, readSidebarSnapshot, () => false);
  const [mobileOpen, setMobileOpen] = useState(false);
  const [closedGroups, setClosedGroups] = useState<Record<string, boolean>>({});

  const groups = useMemo(() => groupNavigation(navigation), [navigation]);

  useEffect(() => {
    if (!mobileOpen) return;
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") setMobileOpen(false);
    }
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [mobileOpen]);

  function toggleGroup(name: string) {
    setClosedGroups((prev) => ({ ...prev, [name]: !prev[name] }));
  }

  function handleDesktopToggle() {
    writeSidebarCollapsed(!desktopCollapsed);
  }

  const shellClass = [
    "channel-shell",
    desktopCollapsed ? "is-collapsed" : "",
    mobileOpen ? "is-mobile-open" : "",
  ]
    .filter(Boolean)
    .join(" ");

  return (
    <div className={shellClass}>
      {mobileOpen ? (
        <button
          type="button"
          className="channel-backdrop"
          aria-label="Đóng menu điều hướng"
          onClick={() => setMobileOpen(false)}
        />
      ) : null}

      <aside
        id="channel-sidebar-nav"
        className="channel-sidebar"
        aria-label="Điều hướng ứng dụng"
      >
        <div className="channel-sidebar-head">
          <Link className="channel-brand" href="/" onClick={() => setMobileOpen(false)}>
            <span className="channel-brand-mark" aria-hidden="true">
              <span />
              <span />
              <span />
            </span>
            <span className="channel-brand-text">
              <strong>Core Banking</strong>
              <small>{appName}</small>
            </span>
          </Link>
          <button
            type="button"
            className="channel-sidebar-close"
            aria-label="Đóng menu"
            onClick={() => setMobileOpen(false)}
          >
            <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
              <path d="M18 6 6 18M6 6l12 12" />
            </svg>
          </button>
        </div>

        <div className="channel-context">
          <span className="channel-context-indicator" aria-hidden="true" />
          <span className="channel-context-text">
            <small>KÊNH DỊCH VỤ</small>
            <strong>{appDescription}</strong>
          </span>
        </div>

        <nav className="channel-nav-scroll" aria-label="Điều hướng chính">
          {groups.map((group, groupIndex) => {
            const hasActiveItem = group.items.some((item) => item.href === activeHref);
            const isGroupClosed =
              !desktopCollapsed && group.name !== null && closedGroups[group.name] === true && !hasActiveItem;

            return (
              <div key={group.name ?? `root-${groupIndex}`} className="channel-nav-group">
                {group.name ? (
                  <button
                    type="button"
                    className="channel-nav-section-btn"
                    aria-expanded={!isGroupClosed}
                    onClick={() => toggleGroup(group.name!)}
                  >
                    <span className="channel-nav-section-label">{group.name}</span>
                    <svg
                      className={isGroupClosed ? "channel-chevron is-closed" : "channel-chevron"}
                      width="14"
                      height="14"
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth="2.2"
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      aria-hidden="true"
                    >
                      <path d="m6 9 6 6 6-6" />
                    </svg>
                  </button>
                ) : null}

                {!isGroupClosed ? (
                  <ul className="channel-navigation">
                    {group.items.map((item) => {
                      const active = activeHref === item.href;
                      return (
                        <li key={item.href}>
                          <Link
                            aria-current={active ? "page" : undefined}
                            title={desktopCollapsed ? item.label : item.description ?? item.label}
                            className={active ? "channel-nav-link is-active" : "channel-nav-link"}
                            href={item.href}
                            onClick={() => setMobileOpen(false)}
                          >
                            <span className="channel-nav-monogram" aria-hidden="true">
                              {shortMonogram(item.label)}
                            </span>
                            <span className="channel-nav-label">{item.label}</span>
                            {item.badge ? (
                              <span className="channel-nav-badge">{item.badge}</span>
                            ) : item.href === "/inbox" ? (
                              <span className="channel-nav-badge">
                                <StaffUnreadBadge />
                              </span>
                            ) : null}
                          </Link>
                        </li>
                      );
                    })}
                  </ul>
                ) : null}
              </div>
            );
          })}
        </nav>

        <div className="channel-sidebar-footer">
          <button
            type="button"
            className="channel-collapse-btn"
            aria-expanded={!desktopCollapsed}
            aria-label={desktopCollapsed ? "Mở rộng thanh điều hướng" : "Thu gọn thanh điều hướng"}
            title={desktopCollapsed ? "Mở rộng menu" : "Thu gọn menu"}
            onClick={handleDesktopToggle}
          >
            <svg
              className={desktopCollapsed ? "channel-collapse-icon is-collapsed" : "channel-collapse-icon"}
              width="16"
              height="16"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              strokeLinecap="round"
              strokeLinejoin="round"
              aria-hidden="true"
            >
              <path d="m15 18-6-6 6-6" />
            </svg>
            <span className="channel-collapse-label">Thu gọn menu</span>
          </button>
          <p className="channel-security-note">
            Dịch vụ ngân hàng xác thực quyền truy cập trên từng tài nguyên.
          </p>
        </div>
      </aside>

      <div className="channel-main">
        <header className="channel-topbar">
          <div className="channel-topbar-left">
            <button
              type="button"
              className="channel-mobile-toggle"
              aria-controls="channel-sidebar-nav"
              aria-expanded={mobileOpen}
              aria-label="Mở menu điều hướng"
              onClick={() => setMobileOpen((prev) => !prev)}
            >
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
                <path d="M4 7h16M4 12h16M4 17h16" />
              </svg>
            </button>
            <button
              type="button"
              className="channel-desktop-toggle"
              aria-controls="channel-sidebar-nav"
              aria-expanded={!desktopCollapsed}
              aria-label={desktopCollapsed ? "Mở rộng thanh điều hướng" : "Thu gọn thanh điều hướng"}
              title={desktopCollapsed ? "Mở rộng menu" : "Thu gọn menu"}
              onClick={handleDesktopToggle}
            >
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                <rect width="18" height="18" x="3" y="3" rx="2" />
                <path d="M9 3v18" />
              </svg>
            </button>
            <span className="channel-topbar-title">{appName}</span>
          </div>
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
