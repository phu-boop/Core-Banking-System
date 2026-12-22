import Link from "next/link";

export function AccessState({
  appName,
  kind,
}: {
  appName: string;
  kind: "unauthorized" | "forbidden";
}) {
  const unauthorized = kind === "unauthorized";
  return (
    <main className="login-screen">
      <section className="login-card" aria-labelledby="access-state-title">
        <p className="eyebrow">{appName}</p>
        <span className="feature-state">{unauthorized ? "UNAUTHORIZED" : "FORBIDDEN"}</span>
        <h1 id="access-state-title">{unauthorized ? "Cần đăng nhập lại" : "Không đủ quyền truy cập"}</h1>
        <p>
          {unauthorized
            ? "Phiên đăng nhập không còn hợp lệ. Hãy xác thực lại để tiếp tục."
            : "Yêu cầu bị từ chối theo quyền truy cập hiện có. Liên hệ quản trị viên nếu bạn cần quyền này."}
        </p>
        <div className="access-actions">
          <Link className="bank-button" href={unauthorized ? "/login" : "/"}>{unauthorized ? "Đăng nhập" : "Về tổng quan"}</Link>
        </div>
      </section>
    </main>
  );
}
