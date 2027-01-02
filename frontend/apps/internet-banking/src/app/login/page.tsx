import { auth, signIn } from "@/auth";
import { redirect } from "next/navigation";

async function signInWithKeycloak() {
  "use server";
  await signIn("keycloak", { redirectTo: "/" });
}

export default async function LoginPage({
  searchParams,
}: {
  searchParams: Promise<{ error?: string }>;
}) {
  const session = await auth();
  if (session && session.error !== "RefreshAccessTokenError") redirect("/");
  const { error } = await searchParams;
  const expired = session?.error === "RefreshAccessTokenError";
  return (
    <main className="login-screen">
      <section className="login-card" aria-labelledby="login-title">
        <div className="login-brand">
          <span className="channel-brand-mark" aria-hidden="true">
            <span />
            <span />
            <span />
          </span>
          <span>
            <strong>Core Banking</strong>
            <small>INTERNET BANKING</small>
          </span>
        </div>
        <p className="eyebrow">TRUY CẬP AN TOÀN</p>
        <h1 id="login-title">Đăng nhập an toàn</h1>
        <p>Xác thực qua Keycloak. Mật khẩu không được gửi hoặc lưu trong ứng dụng.</p>
        {expired ? <p className="state-box error" role="alert">Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.</p> : null}
        {error ? <p className="state-box error" role="alert">Không thể hoàn tất đăng nhập. Hãy thử lại hoặc kiểm tra cấu hình.</p> : null}
        <form action={signInWithKeycloak}>
          <button className="bank-button" type="submit">Tiếp tục với Keycloak</button>
        </form>
        <p className="muted-note">Phiên được bảo vệ bằng cookie HTTP-only. Dịch vụ ngân hàng vẫn kiểm tra quyền trên tài khoản và từng giao dịch.</p>
        <p className="muted-note">
          Chưa có tài khoản?{" "}
          <a className="link-button" href="/register">Đăng ký ngay</a>
        </p>
      </section>
    </main>
  );
}
