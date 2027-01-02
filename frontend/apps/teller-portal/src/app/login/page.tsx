import { auth, signIn } from "@/auth";
import { redirect } from "next/navigation";

async function signInWithKeycloak() {
  "use server";
  if (!process.env.AUTH_KEYCLOAK_ID || !process.env.AUTH_KEYCLOAK_ISSUER) {
    redirect("/login?error=configuration");
  }
  await signIn("keycloak", { redirectTo: "/" }, { prompt: "login" });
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
      <section className="login-card">
        <div className="login-brand">
          <span className="channel-brand-mark" aria-hidden="true">
            <span />
            <span />
            <span />
          </span>
          <span>
            <strong>Core Banking</strong>
            <small>TELLER PORTAL</small>
          </span>
        </div>
        <p className="eyebrow">TRUY CẬP AN TOÀN</p>
        <h1>Đăng nhập nhân viên</h1>
        <p>Xác thực qua OIDC client của kênh Teller. Mỗi giao dịch vẫn cần backend kiểm tra nhân viên và branch scope.</p>
        {expired ? <p className="state-box error" role="alert">Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.</p> : null}
        {error ? <p className="state-box error" role="alert">Chưa cấu hình Keycloak client cho Teller Portal.</p> : null}
        <form action={signInWithKeycloak}><button className="bank-button" type="submit">Tiếp tục với Keycloak</button></form>
        <p className="muted-note">Cần staff client, callback URL, employee identity và branch assignment được provision trước khi bật nghiệp vụ.</p>
      </section>
    </main>
  );
}
