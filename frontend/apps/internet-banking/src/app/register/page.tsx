import type { Metadata } from "next";
import Link from "next/link";
import { RegistrationForm } from "@/components/registration-form";

export const metadata: Metadata = {
  title: "Đăng ký tài khoản — Internet Banking",
};

export default function RegisterPage() {
  return (
    <div className="public-screen">
      <div className="public-shell">
        <div className="public-brand" aria-hidden="true">
          <span className="channel-brand-mark">
            <span />
            <span />
            <span />
          </span>
          <span>
            <strong>Core Banking</strong>
            <small>INTERNET BANKING</small>
          </span>
        </div>

        <header className="page-heading">
          <div>
            <p className="eyebrow">ĐĂNG KÝ TÀI KHOẢN</p>
            <h1>Tạo tài khoản Internet Banking</h1>
            <p>
              Điền thông tin bên dưới. Mã xác nhận (OTP) sẽ được gửi đến email của bạn.
              Tài khoản được kích hoạt ngay sau khi xác nhận OTP thành công; lần đăng nhập
              đầu tiên bạn sẽ được yêu cầu đổi mật khẩu.
            </p>
          </div>
        </header>

        <section className="bank-panel public-card" aria-labelledby="register-form-title">
          <div className="panel-heading">
            <h2 id="register-form-title">Thông tin đăng ký</h2>
            <span className="muted-note">Bước 1 / 2 — Nhập thông tin</span>
          </div>
          <RegistrationForm />
        </section>

        <p className="muted-note">
          Đã có tài khoản?{" "}
          <Link className="link-button" href="/login">Đăng nhập</Link>
          {" "}· Cần hỗ trợ? Liên hệ chi nhánh hoặc hotline của ngân hàng.
        </p>
      </div>
    </div>
  );
}
