import type { Metadata } from "next";
import Link from "next/link";
import { RegistrationForm } from "@/components/registration-form";

export const metadata: Metadata = {
  title: "Đăng ký tài khoản — Internet Banking",
};

export default function RegisterPage() {
  return (
    <main className="login-screen">
      <section className="login-card" aria-labelledby="register-title">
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
        <p className="eyebrow">ĐĂNG KÝ TÀI KHOẢN</p>
        <h1 id="register-title">Tạo tài khoản Internet Banking</h1>
        <p className="muted-note">
          Điền thông tin bên dưới. Mã xác nhận (OTP) sẽ được gửi đến email của bạn.
          Tài khoản sẽ được kích hoạt sau khi xác nhận OTP thành công.
        </p>
        <RegistrationForm />
        <p className="muted-note" style={{ marginTop: 16 }}>
          Đã có tài khoản?{" "}
          <Link className="link-button" href="/login">
            Đăng nhập
          </Link>
        </p>
      </section>
    </main>
  );
}
