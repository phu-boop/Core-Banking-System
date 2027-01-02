"use client";

import { useEffect, useState } from "react";

type StatusPayload = {
  status?: string;
  maskedEmail?: string;
  otpExpiresAt?: string;
  resendRemaining?: number;
  canResend?: boolean;
};

export function RegistrationStatus({ requestId }: { requestId: string }) {
  const [data, setData] = useState<StatusPayload | null>(null);
  const [error, setError] = useState(false);

  useEffect(() => {
    let active = true;
    void fetch(`/api/register/${encodeURIComponent(requestId)}/status`, { cache: "no-store" })
      .then(async (res) => {
        if (!res.ok) throw new Error("status_unavailable");
        const payload = await res.json() as StatusPayload;
        if (active) setData(payload);
      })
      .catch(() => {
        if (active) setError(true);
      });
    return () => { active = false; };
  }, [requestId]);

  return (
    <section className="bank-panel public-card" aria-label="Trạng thái đăng ký">
      <div className="panel-heading">
        <h2>Trạng thái xử lý đăng ký</h2>
      </div>
      {error ? (
        <div className="state-box" role="alert">Chưa thể tải trạng thái đăng ký lúc này.</div>
      ) : !data ? (
        <div className="state-box" role="status">Đang kiểm tra trạng thái đăng ký…</div>
      ) : (
        <div className="state-box" role="status">
          <strong>{data.status ?? "UNKNOWN"}</strong>
          {data.maskedEmail ? <p>Email: {data.maskedEmail}</p> : null}
          {data.otpExpiresAt ? (
            <p>Mã OTP hết hạn: {new Date(data.otpExpiresAt).toLocaleString("vi-VN")}</p>
          ) : null}
          {typeof data.resendRemaining === "number" ? (
            <p>Số lần gửi lại còn lại: {data.resendRemaining}</p>
          ) : null}
        </div>
      )}
    </section>
  );
}
