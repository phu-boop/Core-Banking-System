import type { Metadata } from "next";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Đăng ký thành công — Internet Banking",
};

export default function RegisterCompletePage() {
  return (
    <main className="login-screen">
      <section className="login-card" aria-labelledby="complete-title">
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
        <p className="eyebrow">ĐĂNG KÝ THÀNH CÔNG</p>
        <h1 id="complete-title">Tài khoản đã được tạo</h1>
        <div className="state-box" role="status">
          <strong>Tài khoản của bạn đã được kích hoạt.</strong>
          <p>
            Bạn có thể đăng nhập ngay. Lần đầu tiên đăng nhập sẽ yêu cầu
            đổi mật khẩu trước khi sử dụng dịch vụ.
          </p>
        </div>
        <div className="form-actions" style={{ marginTop: 16 }}>
          <Link className="bank-button" href="/login">
            Đăng nhập ngay
          </Link>
        </div>
        <p className="muted-note" style={{ marginTop: 16 }}>
          Nếu bạn gặp khó khăn khi đăng nhập, hãy liên hệ chi nhánh hoặc hotline
          để được hỗ trợ.
        </p>
      </section>
    </main>
  );
}
