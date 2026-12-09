import Link from "next/link";
import { auth, signIn, signOut } from "@/auth";
import { loadCustomerAccounts, type AccountLookup } from "@/lib/account-api";
import { getToken } from "next-auth/jwt";
import { headers } from "next/headers";
import { redirect } from "next/navigation";
import { connection } from "next/server";

export const instant = false;

function accountMessage(result: AccountLookup) {
  switch (result.status) {
    case "authenticated":
      return null;
    case "forbidden":
      return {
        title: "Bạn chưa được cấp quyền xem tài khoản",
        detail:
          "Hồ sơ Identity chưa có quyền account:read trong phạm vi Party của bạn. Vui lòng liên hệ quản trị viên.",
        className: "directory-warning",
        retry: false,
        signInAgain: false,
      };
    case "unauthorized":
      return {
        title: "Phiên đăng nhập cần được làm mới",
        detail: "Access token không hợp lệ hoặc đã hết hạn. Hãy đăng nhập lại để tiếp tục.",
        className: "directory-warning",
        retry: false,
        signInAgain: true,
      };
    case "configuration-missing":
      return {
        title: "Thiếu cấu hình Account API",
        detail: "Chưa cấu hình ACCOUNT_API_BASE_URL cho frontend.",
        className: "directory-error",
        retry: false,
        signInAgain: false,
      };
    case "unavailable":
      return {
        title: "Dịch vụ tài khoản chưa khả dụng",
        detail: "Không thể tải danh sách tài khoản lúc này. Hãy thử lại sau.",
        className: "directory-error",
        retry: true,
        signInAgain: false,
      };
    case "invalid-response":
      return {
        title: "Phản hồi tài khoản không hợp lệ",
        detail: "Không thể xác nhận dữ liệu từ Account Service. Hãy thử tải lại.",
        className: "directory-error",
        retry: true,
        signInAgain: false,
      };
    default: {
      const exhaustiveCheck: never = result;
      throw new Error(`Unsupported Account API state: ${exhaustiveCheck}`);
    }
  }
}

function statusLabel(status: "ACTIVE" | "BLOCKED" | "CLOSED") {
  switch (status) {
    case "ACTIVE":
      return "Đang hoạt động";
    case "BLOCKED":
      return "Đã khóa";
    case "CLOSED":
      return "Đã đóng";
    default: {
      const exhaustiveCheck: never = status;
      throw new Error(`Unsupported account status: ${exhaustiveCheck}`);
    }
  }
}

async function signOutAction() {
  "use server";
  await signOut({ redirectTo: "/login" });
}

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

  const secret = process.env.AUTH_SECRET;
  if (!secret) {
    throw new Error("AUTH_SECRET must be set in the frontend environment.");
  }
  const token = await getToken({
    req: { headers: await headers() },
    secret,
  });
  const result: AccountLookup = typeof token?.accessToken === "string"
    ? await loadCustomerAccounts(token.accessToken)
    : { status: "unauthorized" };
  const message = accountMessage(result);
  const accounts = result.status === "authenticated" ? result.accounts : null;
  const displayName = session.user?.name ?? session.user?.email ?? "Người dùng";

  return (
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
              số dư và giao dịch không hiển thị tại đây.
            </p>
          </div>
          <span className="secure-label">Chỉ đọc · Theo quyền Identity</span>
        </section>

        {message ? (
          <section className={`directory-message ${message.className}`} role="status">
            <strong>{message.title}</strong>
            <p>{message.detail}</p>
            {message.retry ? (
              <form className="account-retry" action="/accounts" method="get">
                <button className="button button-secondary" type="submit">Thử tải lại</button>
              </form>
            ) : null}
            {message.signInAgain ? (
              <form className="account-retry" action={signInAgainAction}>
                <button className="button button-secondary" type="submit">Đăng nhập lại</button>
              </form>
            ) : null}
          </section>
        ) : null}

        {accounts ? (
          <section className="panel directory-results account-list" aria-labelledby="account-list-title">
            <div className="panel-heading">
              <div>
                <p className="eyebrow">ACCOUNT SERVICE</p>
                <h2 id="account-list-title">Danh sách tài khoản</h2>
              </div>
              <span className="directory-page-count">
                {accounts.length === 1 ? "1 tài khoản" : `${accounts.length} tài khoản`}
              </span>
            </div>
            {accounts.length === 0 ? (
              <div className="account-list-empty" role="status">
                <strong>Bạn chưa có tài khoản</strong>
                <p>Tài khoản sẽ xuất hiện tại đây sau khi được liên kết với hồ sơ của bạn.</p>
              </div>
            ) : (
              <div className="directory-table-scroll">
                <table className="directory-table account-list-table">
                  <thead>
                    <tr>
                      <th scope="col">SỐ TÀI KHOẢN</th>
                      <th scope="col">LOẠI TÀI KHOẢN</th>
                      <th scope="col">TIỀN TỆ</th>
                      <th scope="col">TRẠNG THÁI</th>
                    </tr>
                  </thead>
                  <tbody>
                    {accounts.map((account) => (
                      <tr key={account.accountId}>
                        <td><code>{account.maskedAccountNumber}</code></td>
                        <td>{account.accountType}</td>
                        <td>{account.currency}</td>
                        <td>
                          <span className={`directory-status ${account.status === "ACTIVE" ? "is-active" : "is-disabled"}`}>
                            {statusLabel(account.status)} ({account.status})
                          </span>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            <p className="directory-disclaimer">
              Account Service xác định quyền truy cập theo Party của Identity. Số dư, giao dịch
              và thao tác tài khoản không thuộc màn hình này.
            </p>
          </section>
        ) : null}
      </main>
    </div>
  );
}
