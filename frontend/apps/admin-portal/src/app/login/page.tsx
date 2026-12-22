import { auth, signIn } from "@/auth";
import { redirect } from "next/navigation";

async function signInWithKeycloak() {
  "use server";
  if (!process.env.AUTH_KEYCLOAK_ID || !process.env.AUTH_KEYCLOAK_ISSUER) {
    redirect("/login?error=configuration");
  }
  await signIn("keycloak", { redirectTo: "/" });
}

export default async function LoginPage({
  searchParams,
}: {
  searchParams: Promise<{ error?: string }>;
}) {
  if (await auth()) redirect("/");
  const { error } = await searchParams;
  return (
    <main className="login-screen">
      <section className="login-card">
        <p className="eyebrow">ADMIN PORTAL</p>
        <h1>Đăng nhập quản trị</h1>
        <p>Đăng nhập qua OIDC client riêng của kênh Admin. Quyền quản trị được backend xác minh.</p>
        {error ? <p className="state-box error" role="alert">Chưa cấu hình Keycloak client cho Admin Portal.</p> : null}
        <form action={signInWithKeycloak}><button className="bank-button" type="submit">Tiếp tục với Keycloak</button></form>
        <p className="muted-note">Cần client, callback URL và roles được realm administrator provision.</p>
      </section>
    </main>
  );
}
