import Link from "next/link";
import { auth, signIn } from "@/auth";
import { signOutAction } from "@/app/actions";
import { WorkspaceSidebar } from "@/components/workspace-sidebar";
import { redirect } from "next/navigation";
import { connection } from "next/server";
import { RetailTransferForm } from "./transfer-form-client";

export const instant = false;

async function signInAgainAction() {
  "use server";
  await signIn("keycloak", { redirectTo: "/transfers/internal" });
}

export default async function RetailInternalTransferPage() {
  await connection();
  const session = await auth();
  if (!session) {
    redirect("/login");
  }

  const displayName = session.user?.name ?? session.user?.email ?? "Người dùng";

  return (
    <div className="app-shell">
      <WorkspaceSidebar activeHref="/transfers/internal" />
      <div className="main-region">
        <div className="directory-shell transfer-shell">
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

          <main className="directory-main transfer-main">
            <nav className="directory-breadcrumbs" aria-label="Đường dẫn">
              <Link href="/">Tổng quan</Link>
              <span aria-hidden="true">/</span>
              <span aria-current="page">Chuyển tiền nội bộ</span>
            </nav>
            <section className="directory-heading" aria-labelledby="transfer-title">
              <div>
                <p className="eyebrow">CHUYỂN TIỀN RETAIL</p>
                <h1 id="transfer-title">Chuyển tiền nội bộ</h1>
                <p>
                  Chọn hai tài khoản đang hoạt động thuộc hồ sơ của bạn. Giao dịch chỉ hoàn tất
                  khi Ledger xác nhận trạng thái.
                </p>
              </div>
              <span className="secure-label">VND · Có bước xác nhận</span>
            </section>

            <RetailTransferForm signInAgainAction={signInAgainAction} />
          </main>
        </div>
      </div>
    </div>
  );
}
