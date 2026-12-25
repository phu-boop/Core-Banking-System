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
    <main className="login-screen">
      <section className="login-card" aria-labelledby="verify-title">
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
        <p className="eyebrow">XÁC NHẬN EMAIL</p>
        <h1 id="verify-title">Nhập mã OTP</h1>
        <OtpVerifyForm requestId={requestId} maskedEmail={decodeURIComponent(email)} />
        <p className="muted-note" style={{ marginTop: 16 }}>
          <Link className="link-button" href="/register">
            Quay lại
          </Link>
        </p>
      </section>
    </main>
  );
}
