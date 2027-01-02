"use client";

import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { parseProblem, toastForError } from "@/lib/api-error";
import { toast } from "sonner";

const RESEND_COOLDOWN_SECONDS = 60;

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
  const [resending, setResending] = useState(false);
  const [fieldError, setFieldError] = useState<string | null>(null);
  const [cooldownSec, setCooldownSec] = useState(RESEND_COOLDOWN_SECONDS);
  const [verifyKey] = useState(() => crypto.randomUUID());
  const resendKey = useRef<string | null>(null);
  const cooldownTimer = useRef<ReturnType<typeof setInterval> | null>(null);

  function clearCooldown() {
    if (cooldownTimer.current !== null) {
      clearInterval(cooldownTimer.current);
      cooldownTimer.current = null;
    }
  }

  function startCooldown() {
    clearCooldown();
    setCooldownSec(RESEND_COOLDOWN_SECONDS);
    cooldownTimer.current = setInterval(() => {
      setCooldownSec((prev) => {
        if (prev <= 1) {
          clearCooldown();
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
  }

  // Start countdown on mount so user must wait before first resend
  useEffect(() => {
    const timer = setInterval(() => {
      setCooldownSec((prev) => {
        if (prev <= 1) {
          clearInterval(timer);
          if (cooldownTimer.current === timer) {
            cooldownTimer.current = null;
          }
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
    cooldownTimer.current = timer;
    return () => clearCooldown();
  }, []);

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
            "Idempotency-Key": verifyKey,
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
          "REGISTRATION.OTP_EXPIRED": "Mã OTP đã hết hạn. Hãy gửi lại mã mới.",
          "REGISTRATION.OTP_MAX_ATTEMPTS": "Đã nhập sai quá nhiều lần. Yêu cầu bị từ chối.",
          "REGISTRATION.STATUS_INVALID": "Yêu cầu đăng ký không còn hợp lệ.",
          "REGISTRATION.MAPPING_CONFLICT": "Tài khoản bị xung đột. Vui lòng liên hệ ngân hàng.",
          "INTERNAL.DEPENDENCY_UNAVAILABLE": "Dịch vụ tạm thời không khả dụng, vui lòng thử lại.",
          "unavailable": "Dịch vụ tạm thời không khả dụng, vui lòng thử lại.",
        });
        return;
      }

      const data = payload as { passwordSetupEmailSent?: boolean } | null;
      const emailSent = data?.passwordSetupEmailSent === true;
      router.push(`/register/complete?requestId=${encodeURIComponent(requestId)}&passwordEmail=${emailSent ? "sent" : "pending"}`);
    } finally {
      setBusy(false);
    }
  }

  async function handleResend() {
    if (resending || cooldownSec > 0) return;
    setResending(true);
    resendKey.current ??= crypto.randomUUID();

    try {
      const response = await fetch(
        `/api/register/${encodeURIComponent(requestId)}/resend`,
        {
          method: "POST",
          headers: {
            "Accept": "application/json",
            "Idempotency-Key": resendKey.current,
          },
          credentials: "same-origin",
        },
      );

      const payload: unknown = await response.json().catch(() => null);

      if (!response.ok) {
        const problem = parseProblem(payload);
        const legacyError = (payload as { error?: string } | null)?.error;
        const errorToken = problem?.code ?? legacyError ?? "unavailable";
        toastForError(errorToken, problem, {
          "REGISTRATION.RESEND_COOLDOWN": "Vui lòng chờ trước khi gửi lại mã.",
          "REGISTRATION.RESEND_LIMIT_EXCEEDED": "Đã đạt giới hạn gửi lại mã.",
          "REGISTRATION.EXPIRED": "Yêu cầu đăng ký đã hết hạn. Vui lòng đăng ký lại.",
          "REGISTRATION.STATUS_INVALID": "Không thể gửi lại mã ở trạng thái này.",
          "unavailable": "Dịch vụ tạm thời không khả dụng, vui lòng thử lại.",
        });
        return;
      }

      toast.success("Đã gửi lại mã OTP mới. Vui lòng kiểm tra hộp thư email.");
      resendKey.current = null;
      setOtpCode("");
      setFieldError(null);
      startCooldown();
    } finally {
      setResending(false);
    }
  }

  const resendDisabled = resending || cooldownSec > 0;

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

        <button
          className="bank-button secondary"
          disabled={resendDisabled}
          onClick={() => void handleResend()}
          type="button"
        >
          {resending
            ? "Đang gửi…"
            : cooldownSec > 0
              ? `Gửi lại mã (${cooldownSec}s)`
              : "Gửi lại mã"}
        </button>
      </div>

      <p className="muted-note">
        Chưa nhận được email? Nhấn &quot;Gửi lại mã&quot; sau khi hết thời gian chờ.
        Nếu vẫn không nhận được, vui lòng liên hệ ngân hàng để được hỗ trợ.
      </p>
    </form>
  );
}
