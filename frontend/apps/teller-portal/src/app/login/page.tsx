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
        <p className="eyebrow">TELLER PORTAL</p>
        <h1>Đăng nhập nhân viên</h1>
        <p>Xác thực qua OIDC client của kênh Teller. Mỗi giao dịch vẫn cần backend kiểm tra nhân viên và branch scope.</p>
        {error ? <p className="state-box error" role="alert">Chưa cấu hình Keycloak client cho Teller Portal.</p> : null}
        <form action={signInWithKeycloak}><button className="bank-button" type="submit">Tiếp tục với Keycloak</button></form>
        <p className="muted-note">Cần staff client, callback URL, employee identity và branch assignment được provision trước khi bật nghiệp vụ.</p>
      </section>
    </main>
  );
}
