import type { Metadata } from "next";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Đăng ký thành công — Internet Banking",
};

export default function RegisterCompletePage() {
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
            <p className="eyebrow">ĐĂNG KÝ THÀNH CÔNG</p>
            <h1>Tài khoản đã được tạo</h1>
            <p>
              Tài khoản của bạn đã được kích hoạt và sẵn sàng sử dụng. Lần đầu tiên
              đăng nhập, hệ thống sẽ yêu cầu bạn đổi mật khẩu trước khi truy cập dịch vụ.
            </p>
          </div>
        </header>

        <section className="bank-panel public-card" aria-labelledby="complete-title">
          <div className="panel-heading">
            <h2 id="complete-title">Bước tiếp theo</h2>
          </div>
          <div className="state-box" role="status">
            <strong>Tài khoản đã kích hoạt</strong>
            <p>
              Nhấn "Đăng nhập ngay" để bắt đầu. Nếu gặp khó khăn khi đăng nhập, hãy liên
              hệ chi nhánh hoặc hotline của ngân hàng để được hỗ trợ.
            </p>
          </div>
          <div className="public-footer-actions">
            <Link className="bank-button" href="/login">Đăng nhập ngay</Link>
            <Link className="bank-button secondary" href="/register">Đăng ký tài khoản khác</Link>
          </div>
        </section>
      </div>
    </div>
  );
}
