"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import type { FormEvent } from "react";
import { parseProblem, toastForError } from "@/lib/api-error";

export function OtpVerifyForm({
  requestId,
  maskedEmail,
}: {
  requestId: string;
  maskedEmail: string;
}) {
  const router = useRouter();
  const [otpCode, setOtpCode] = useState("");
  const [busy, setBusy] = useState(false);
  const [fieldError, setFieldError] = useState<string | null>(null);
  const [idempotencyKey] = useState(() => crypto.randomUUID());

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;

    const trimmed = otpCode.trim();
    if (!trimmed.match(/^\d{6}$/)) {
      setFieldError("Vui lòng nhập đúng 6 chữ số.");
      return;
    }
    setFieldError(null);
    setBusy(true);

    try {
      const response = await fetch(
        `/api/register/${encodeURIComponent(requestId)}/verify`,
        {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "Accept": "application/json",
            "Idempotency-Key": idempotencyKey,
          },
          body: JSON.stringify({ otpCode: trimmed }),
          credentials: "same-origin",
        },
      );

      const payload: unknown = await response.json().catch(() => null);

      if (!response.ok) {
        const problem = parseProblem(payload);
        const legacyError = (payload as { error?: string } | null)?.error;
        const errorToken = problem?.code ?? legacyError ?? "unavailable";
        toastForError(errorToken, problem, {
          "REGISTRATION.OTP_INVALID": "Mã OTP không đúng. Vui lòng kiểm tra lại.",
          "REGISTRATION.OTP_EXPIRED": "Mã OTP đã hết hạn. Vui lòng đăng ký lại.",
          "REGISTRATION.OTP_MAX_ATTEMPTS": "Đã nhập sai quá nhiều lần. Yêu cầu bị từ chối.",
          "REGISTRATION.DUPLICATE": "Username hoặc email đã được đăng ký",
          "CONFIGURATION_MISSING": "Đăng ký trực tuyến chưa được bật ở môi trường này.",
          "INTERNAL.DEPENDENCY_UNAVAILABLE": "Dịch vụ tạm thời không khả dụng, vui lòng thử lại.",
          "OTP_INVALID": "Mã OTP không đúng. Vui lòng kiểm tra lại.",
          "OTP_EXPIRED": "Mã OTP đã hết hạn. Vui lòng đăng ký lại.",
          "OTP_MAX_ATTEMPTS": "Đã nhập sai quá nhiều lần. Yêu cầu bị từ chối.",
          "unavailable": "Dịch vụ tạm thời không khả dụng, vui lòng thử lại.",
        });
        return;
      }

      router.push("/register/complete");
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="bank-form" onSubmit={(e) => void submit(e)} noValidate>
      <p>
        Mã OTP đã được gửi đến <strong>{maskedEmail}</strong>.
        Vui lòng kiểm tra hộp thư email (bao gồm thư mục spam).
      </p>
      <p className="muted-note">Mã OTP có hiệu lực trong 15 phút và chỉ dùng được một lần.</p>

      <label>
        Mã OTP (6 chữ số) <span aria-hidden="true">*</span>
        <input
          autoComplete="one-time-code"
          inputMode="numeric"
          maxLength={6}
          pattern="\d{6}"
          required
          value={otpCode}
          onChange={(e) => {
            setOtpCode(e.target.value.replace(/\D/g, "").slice(0, 6));
            setFieldError(null);
          }}
          placeholder="123456"
          className="otp-input"
        />
      </label>

      {fieldError ? <p className="field-error" role="alert">{fieldError}</p> : null}

      <div className="form-actions">
        <button className="bank-button" disabled={busy} type="submit">
          {busy ? "Đang xác nhận…" : "Xác nhận mã OTP — Hoàn tất đăng ký"}
        </button>
      </div>

      <p className="muted-note">
        Chưa nhận được email? Mã OTP sẽ hết hạn sau 15 phút.
        Nếu không nhận được, vui lòng liên hệ ngân hàng để được hỗ trợ.
      </p>
    </form>
  );
}
