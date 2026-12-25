import type { Metadata } from "next";
import Link from "next/link";
import { redirect } from "next/navigation";
import { OtpVerifyForm } from "@/components/otp-verify-form";

export const metadata: Metadata = {
  title: "Xác nhận OTP — Internet Banking",
};

export default async function VerifyOtpPage({
  searchParams,
}: {
  searchParams: Promise<{ requestId?: string; email?: string }>;
}) {
  const { requestId, email } = await searchParams;
  if (!requestId || !email) redirect("/register");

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
            <p className="eyebrow">XÁC NHẬN EMAIL</p>
            <h1>Nhập mã OTP</h1>
            <p>
              Mã OTP gồm 6 chữ số đã được gửi đến email bạn đăng ký. Mã có hiệu lực
              trong 15 phút và chỉ dùng được một lần.
            </p>
          </div>
        </header>

        <section className="bank-panel public-card" aria-labelledby="verify-form-title">
          <div className="panel-heading">
            <h2 id="verify-form-title">Mã xác nhận</h2>
            <span className="muted-note">Bước 2 / 2 — Xác nhận OTP</span>
          </div>
          <OtpVerifyForm requestId={requestId} maskedEmail={decodeURIComponent(email)} />
        </section>

        <p className="muted-note">
          <Link className="link-button" href="/register">Quay lại bước nhập thông tin</Link>
        </p>
      </div>
    </div>
  );
}
