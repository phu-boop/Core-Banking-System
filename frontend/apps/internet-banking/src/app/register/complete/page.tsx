import type { Metadata } from "next";
import Link from "next/link";
import { RegistrationStatus } from "@/components/registration-status";

export const metadata: Metadata = {
  title: "Đăng ký thành công — Internet Banking",
};

export default async function RegisterCompletePage({
  searchParams,
}: {
  searchParams: Promise<{ passwordEmail?: string; requestId?: string }>;
}) {
  const { passwordEmail, requestId } = await searchParams;
  const emailSent = passwordEmail === "sent";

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
            {emailSent ? (
              <p>
                Chúng tôi đã gửi email hướng dẫn đặt mật khẩu đến địa chỉ email của bạn.
                Vui lòng kiểm tra hộp thư (bao gồm thư mục spam) và làm theo hướng dẫn để
                đặt mật khẩu. Sau khi đặt mật khẩu, bạn có thể đăng nhập.
              </p>
            ) : (
              <p>
                Tài khoản của bạn đã được tạo. Chúng tôi chưa gửi được email đặt mật
                khẩu — vui lòng liên hệ ngân hàng để được hỗ trợ.
              </p>
            )}
          </div>
        </header>

        <section className="bank-panel public-card" aria-labelledby="complete-title">
          <div className="panel-heading">
            <h2 id="complete-title">Bước tiếp theo</h2>
          </div>
          <div className="state-box" role="status">
            {emailSent ? (
              <>
                <strong>Email đặt mật khẩu đã được gửi</strong>
                <p>
                  Kiểm tra hộp thư của bạn và làm theo hướng dẫn để đặt mật khẩu. Sau khi
                  hoàn tất, nhấn &quot;Đăng nhập ngay&quot; để truy cập dịch vụ.
                </p>
              </>
            ) : (
              <>
                <strong>Chưa gửi được email đặt mật khẩu</strong>
                <p>
                  Vui lòng liên hệ chi nhánh hoặc hotline của ngân hàng để được hỗ trợ
                  đặt mật khẩu và truy cập tài khoản.
                </p>
              </>
            )}
          </div>
          <div className="public-footer-actions">
            <Link className="bank-button" href="/login">Đăng nhập ngay</Link>
            <Link className="bank-button secondary" href="/register">Đăng ký tài khoản khác</Link>
          </div>
        </section>
        {requestId ? <RegistrationStatus requestId={requestId} /> : null}
      </div>
    </div>
  );
}
