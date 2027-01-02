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
            <small>ADMIN PORTAL</small>
          </span>
        </div>
        <p className="eyebrow">TRUY CẬP AN TOÀN</p>
        <h1>Đăng nhập quản trị</h1>
        <p>Đăng nhập qua OIDC client riêng của kênh Admin. Quyền quản trị được backend xác minh.</p>
        {expired ? <p className="state-box error" role="alert">Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.</p> : null}
        {error ? <p className="state-box error" role="alert">Chưa cấu hình Keycloak client cho Admin Portal.</p> : null}
        <form action={signInWithKeycloak}><button className="bank-button" type="submit">Tiếp tục với Keycloak</button></form>
        <p className="muted-note">Cần client, callback URL và roles được realm administrator provision.</p>
      </section>
    </main>
  );
}
