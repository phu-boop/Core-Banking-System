import Link from "next/link";
import { auth } from "@/auth";
import { signOutAction } from "@/app/actions";
import { WorkspaceSidebar } from "@/components/workspace-sidebar";
import { loadIdentityDirectory, type IdentityDirectoryLookup } from "@/lib/identity-directory-api";
import { getToken } from "next-auth/jwt";
import { headers } from "next/headers";
import { redirect } from "next/navigation";
import { connection } from "next/server";

const userIdPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
const pageSize = 50;

export const instant = false;

type UserDirectoryPageProps = {
  searchParams: Promise<{ userId?: string | string[]; offset?: string | string[] }>;
};

function firstValue(value: string | string[] | undefined): string | undefined {
  return Array.isArray(value) ? value[0] : value;
}

function formatDate(value: string | null): string {
  if (!value) {
    return "Không thời hạn";
  }
  return new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(new Date(value));
}

function directoryMessage(result: IdentityDirectoryLookup | "invalid-query") {
  if (result === "invalid-query") {
    return {
      title: "Mã người dùng không hợp lệ",
      detail: "Hãy tìm bằng đầy đủ UUID của hồ sơ.",
      className: "directory-error",
    };
  }
  switch (result.status) {
    case "authenticated":
      return null;
    case "forbidden":
      return {
        title: "Bạn chưa được cấp quyền tra cứu",
        detail:
          "Tài khoản chưa có vai trò đọc danh bạ hoặc chưa được cấp Party scope. Liên hệ Identity administrator.",
        className: "directory-warning",
      };
    case "unauthorized":
      return {
        title: "Phiên đăng nhập cần được làm mới",
        detail: "Đăng xuất và đăng nhập lại để tiếp tục.",
        className: "directory-warning",
      };
    case "configuration-missing":
      return {
        title: "Thiếu cấu hình Identity API",
        detail: "Chưa cấu hình IDENTITY_API_BASE_URL cho frontend.",
        className: "directory-error",
      };
    case "unavailable":
      return {
        title: "Identity Service chưa khả dụng",
        detail: "Không thể tải danh bạ. Hãy thử lại sau hoặc liên hệ vận hành.",
        className: "directory-error",
      };
    case "invalid-response":
      return {
        title: "Phản hồi danh bạ không hợp lệ",
        detail: "Không thể xác nhận dữ liệu từ Identity Service.",
        className: "directory-error",
      };
    default: {
      const exhaustiveCheck: never = result;
      throw new Error(`Unsupported directory result: ${exhaustiveCheck}`);
    }
  }
}

export default async function UserDirectoryPage({ searchParams }: UserDirectoryPageProps) {
  await connection();
  const session = await auth();
  if (!session) {
    redirect("/login");
  }

  const query = await searchParams;
  const requestedUserId = firstValue(query.userId)?.trim();
  const rawOffset = firstValue(query.offset);
  const parsedOffset = rawOffset === undefined ? 0 : Number(rawOffset);
  const offsetIsValid =
    Number.isSafeInteger(parsedOffset) && parsedOffset >= 0 && parsedOffset <= 10_000;
  const queryIsValid =
    offsetIsValid && (!requestedUserId || userIdPattern.test(requestedUserId));
  const searchUserId = requestedUserId || undefined;
  const secret = process.env.AUTH_SECRET;
  if (!secret) {
    throw new Error("AUTH_SECRET must be set in the frontend environment.");
  }
  const token = await getToken({
    req: { headers: await headers() },
    secret,
  });
  const result: IdentityDirectoryLookup | "invalid-query" = !queryIsValid
    ? "invalid-query"
    : typeof token?.accessToken === "string"
      ? await loadIdentityDirectory(token.accessToken, {
          userId: searchUserId,
          offset: parsedOffset,
          limit: pageSize,
        })
      : { status: "unauthorized" };
  const message = directoryMessage(result);
  const directory = result !== "invalid-query" && result.status === "authenticated"
    ? result.directory
    : null;
  const pageOutOfRange =
    directory !== null && directory.total > 0 && directory.offset >= directory.total;
  const displayName = session.user?.name ?? session.user?.email ?? "Người dùng";
  const pageLink = (nextOffset: number) => {
    const params = new URLSearchParams();
    if (searchUserId) {
      params.set("userId", searchUserId);
    }
    params.set("offset", nextOffset.toString());
    return `/admin/users?${params.toString()}`;
  };

  return (
    <div className="app-shell">
      <WorkspaceSidebar activeHref="/admin/users" />
      <div className="main-region">
        <div className="directory-shell">
          <header className="directory-topbar">
            <Link className="directory-brand" href="/" aria-label="Trở về tổng quan">
              <span className="directory-brand-mark" aria-hidden="true">CB</span>
              <span>
                <strong>Core Banking</strong>
                <small>IDENTITY OPERATIONS</small>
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
              <span aria-current="page">Quản lý người dùng</span>
            </nav>
            <section className="directory-heading" aria-labelledby="directory-title">
              <div>
                <p className="eyebrow">IDENTITY · PARTY-SCOPED</p>
                <h1 id="directory-title">Quản lý người dùng</h1>
                <p>
                  Chỉ hiển thị hồ sơ thuộc Party được cấp quyền. Màn hình này chỉ đọc; thay đổi quyền
                  vẫn thực hiện qua quy trình operator riêng.
                </p>
              </div>
              <span className="secure-label">Tra cứu được bảo vệ</span>
            </section>

            <section className="panel directory-panel" aria-labelledby="directory-search-title">
          <div className="panel-heading">
            <div>
              <p className="eyebrow">TRA CỨU CÓ PHẠM VI</p>
              <h2 id="directory-search-title">Tìm hồ sơ</h2>
            </div>
            {directory ? <span className="directory-count">{directory.total} hồ sơ</span> : null}
          </div>
          <form className="directory-search" method="get">
            <label htmlFor="userId">ID người dùng chính xác</label>
            <div className="directory-search-controls">
              <input
                autoComplete="off"
                id="userId"
                name="userId"
                placeholder="xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
                defaultValue={searchUserId}
                aria-describedby="directory-search-help"
              />
              <button className="button button-primary" type="submit">Tìm hồ sơ</button>
              {searchUserId ? (
                <Link className="button button-secondary" href="/admin/users">Xóa bộ lọc</Link>
              ) : null}
            </div>
            <p id="directory-search-help">
              Không tìm theo tên, email hoặc dữ liệu khách hàng; ID ngoài phạm vi được cấp sẽ không
              được tiết lộ.
            </p>
          </form>
            </section>

            {message ? (
              <section className={`directory-message ${message.className}`} role="status">
                <strong>{message.title}</strong>
                <p>{message.detail}</p>
              </section>
            ) : null}

            {directory ? (
              <section className="panel directory-results" aria-labelledby="directory-results-title">
            <div className="panel-heading">
              <div>
                <p className="eyebrow">HỒ SƠ TRONG PARTY ĐƯỢC CẤP</p>
                <h2 id="directory-results-title">Kết quả tra cứu</h2>
              </div>
              <span className="directory-page-count">
                {directory.total === 0
                  ? "Không có kết quả"
                  : pageOutOfRange
                    ? "Trang ngoài phạm vi"
                    : `${directory.offset + 1}–${Math.min(
                        directory.offset + directory.users.length,
                        directory.total,
                      )} / ${directory.total}`}
              </span>
            </div>
            {directory.users.length === 0 ? (
              <div className="directory-empty" role="status">
                <p>
                  {directory.total === 0
                    ? "Không có hồ sơ phù hợp trong phạm vi Party được cấp."
                    : "Trang này không có hồ sơ. Hãy quay lại trang cuối cùng có dữ liệu."}
                </p>
                {pageOutOfRange ? (
                  <Link
                    className="button button-secondary"
                    href={pageLink(
                      Math.floor((directory.total - 1) / pageSize) * pageSize,
                    )}
                  >
                    Về trang cuối
                  </Link>
                ) : null}
              </div>
            ) : (
              <div className="directory-table-scroll">
                <table className="directory-table">
                  <thead>
                    <tr>
                      <th scope="col">ID NGƯỜI DÙNG</th>
                      <th scope="col">TRẠNG THÁI MAPPING</th>
                      <th scope="col">PARTY</th>
                      <th scope="col">ROLE ASSIGNMENTS</th>
                    </tr>
                  </thead>
                  <tbody>
                    {directory.users.map((user) => (
                      <tr key={user.userId}>
                        <td><code>{user.userId}</code></td>
                        <td>
                          <span className={`directory-status ${user.status === "ACTIVE" ? "is-active" : "is-disabled"}`}>
                            {user.status === "ACTIVE" ? "Đang hoạt động" : "Đã vô hiệu hóa"}
                          </span>
                        </td>
                        <td>{user.partyId ? <code>{user.partyId}</code> : "Chưa liên kết"}</td>
                        <td>
                          {user.assignments.length === 0 ? (
                            <span className="directory-empty-assignment">Chưa có assignment</span>
                          ) : (
                            <details className="directory-assignment-details">
                              <summary>{user.assignments.length} assignment</summary>
                              <ul>
                                {user.assignments.map((assignment) => (
                                  <li
                                    key={`${assignment.roleCode}:${assignment.roleVersion}:${assignment.scopeType}:${assignment.scopeId}:${assignment.validFrom}`}
                                  >
                                    <strong>{assignment.displayName}</strong>
                                    <span>{assignment.roleCode} · v{assignment.roleVersion}</span>
                                    <span>
                                      {assignment.scopeType} · <code>{assignment.scopeId}</code>
                                    </span>
                                    <span>Trạng thái: {assignment.status}</span>
                                    <span>
                                      Hiệu lực: {formatDate(assignment.validFrom)} —{" "}
                                      {formatDate(assignment.expiresAt)}
                                    </span>
                                  </li>
                                ))}
                              </ul>
                            </details>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
            {directory.total > pageSize && !pageOutOfRange ? (
              <nav className="directory-pagination" aria-label="Phân trang kết quả">
                {directory.offset > 0 ? (
                  <Link className="button button-secondary" href={pageLink(Math.max(0, directory.offset - pageSize))}>
                    Trước
                  </Link>
                ) : <span />}
                {directory.offset + directory.users.length < directory.total ? (
                  <Link className="button button-secondary" href={pageLink(directory.offset + pageSize)}>
                    Tiếp
                  </Link>
                ) : <span />}
              </nav>
            ) : null}
            <p className="directory-disclaimer">
              Trạng thái assignment và thời hạn được hiển thị đúng như Identity trả về. Dịch vụ
              nghiệp vụ vẫn tự xác thực quyền trên tài nguyên; màn hình này không cấp quyền.
            </p>
              </section>
            ) : null}
          </main>
        </div>
      </div>
    </div>
  );
}
