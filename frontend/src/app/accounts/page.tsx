import Link from "next/link";
import { auth, signIn } from "@/auth";
import { signOutAction } from "@/app/actions";
import { WorkspaceSidebar } from "@/components/workspace-sidebar";
import { AccountListClient } from "./account-list-client";
import { redirect } from "next/navigation";
import { connection } from "next/server";

export const instant = false;

async function signInAgainAction() {
  "use server";
  await signIn("keycloak", { redirectTo: "/accounts" });
}

export default async function AccountsPage() {
  await connection();
  const session = await auth();
  if (!session) {
    redirect("/login");
  }

  const displayName = session.user?.name ?? session.user?.email ?? "Người dùng";

  return (
    <div className="app-shell">
      <WorkspaceSidebar activeHref="/accounts" />
      <div className="main-region">
        <div className="directory-shell">
          <header className="directory-topbar">
            <Link className="directory-brand" href="/" aria-label="Trở về tổng quan">
              <span className="directory-brand-mark" aria-hidden="true">CB</span>
              <span>
                <strong>Core Banking</strong>
                <small>CUSTOMER ACCOUNTS</small>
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
              <span aria-current="page">Tài khoản</span>
            </nav>
            <section className="directory-heading" aria-labelledby="accounts-title">
              <div>
                <p className="eyebrow">TÀI KHOẢN CỦA BẠN</p>
                <h1 id="accounts-title">Tài khoản</h1>
                <p>
                  Danh sách chỉ gồm tài khoản thuộc hồ sơ của bạn. Số tài khoản được che một phần;
                  số dư hiển thị là số dư đã ghi sổ từ Ledger, không phải số dư khả dụng.
                </p>
              </div>
              <span className="secure-label">Chỉ đọc · Theo quyền Identity</span>
            </section>

            <AccountListClient signInAgainAction={signInAgainAction} />
          </main>
        </div>
      </div>
    </div>
  );
}
