import Link from "next/link";
import { auth } from "@/auth";
import { signOutAction } from "@/app/actions";
import { WorkspaceSidebar } from "@/components/workspace-sidebar";
import { redirect } from "next/navigation";
import { connection } from "next/server";
import { NotificationInbox } from "./notification-inbox";

export const instant = false;

export default async function NotificationsPage() {
  await connection();
  const session = await auth();
  if (!session) {
    redirect("/login");
  }
  const displayName = session.user?.name ?? session.user?.email ?? "Người dùng";

  return (
    <div className="app-shell">
      <WorkspaceSidebar activeHref="/notifications" />
      <div className="main-region">
        <div className="directory-shell">
          <header className="directory-topbar">
            <Link className="directory-brand" href="/" aria-label="Trở về tổng quan">
              <span className="directory-brand-mark" aria-hidden="true">CB</span>
              <span>
                <strong>Core Banking</strong>
                <small>INTERNET BANKING</small>
              </span>
            </Link>
            <div className="directory-account">
              <span title={displayName}>{displayName}</span>
              <form action={signOutAction}>
                <button className="logout-button" type="submit">Đăng xuất</button>
              </form>
            </div>
          </header>

          <main className="directory-main">
            <nav className="directory-breadcrumbs" aria-label="Đường dẫn">
              <Link href="/">Tổng quan</Link>
              <span aria-hidden="true">/</span>
              <span aria-current="page">Thông báo</span>
            </nav>
            <section className="directory-heading" aria-labelledby="notifications-title">
              <div>
                <p className="eyebrow">HỘP THƯ CÁ NHÂN</p>
                <h1 id="notifications-title">Thông báo</h1>
                <p>Thông báo chỉ hiển thị cho người dùng đã khởi tạo giao dịch.</p>
              </div>
            </section>
            <NotificationInbox />
          </main>
        </div>
      </div>
    </div>
  );
}
