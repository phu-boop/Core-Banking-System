"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import type { FormEvent } from "react";
import { DateOfBirthPicker } from "@corebank/ui/date-of-birth-picker";
import { parseProblem, toastForError } from "@/lib/api-error";

type RequestType = "NEW_CUSTOMER" | "LINK_EXISTING_PARTY";

type FormState = {
  requestType: RequestType;
  username: string;
  email: string;
  firstName: string;
  lastName: string;
  dateOfBirth: string;
  nationalIdHash: string;
  partyId: string;
  displayName: string;
  note: string;
};

const EMPTY: FormState = {
  requestType: "NEW_CUSTOMER",
  username: "",
  email: "",
  firstName: "",
  lastName: "",
  dateOfBirth: "",
  nationalIdHash: "",
  partyId: "",
  displayName: "",
  note: "",
};

function maskEmail(email: string): string {
  const at = email.indexOf("@");
  if (at <= 1) return "***" + email.slice(at);
  return email[0] + "***" + email.slice(at);
}

export function RegistrationForm() {
  const router = useRouter();
  const [form, setForm] = useState<FormState>(EMPTY);
  const [busy, setBusy] = useState(false);
  const [fieldError, setFieldError] = useState<string | null>(null);
  const [idempotencyKey] = useState(() => crypto.randomUUID());

  function update<K extends keyof FormState>(key: K, value: FormState[K]) {
    setForm((prev) => ({ ...prev, [key]: value }));
    setFieldError(null);
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;

    // Client-side validation
    if (!form.username.match(/^[a-zA-Z0-9._\-]{1,80}$/)) {
      setFieldError("Username chỉ dùng chữ cái, số, dấu chấm, gạch ngang, gạch dưới (tối đa 80 ký tự).");
      return;
    }
    if (!form.email.includes("@") || form.email.length > 320) {
      setFieldError("Email không hợp lệ.");
      return;
    }
    if (!form.firstName.trim() || !form.lastName.trim()) {
      setFieldError("Họ và tên là bắt buộc.");
      return;
    }
    if (!form.dateOfBirth) {
      setFieldError("Ngày sinh là bắt buộc.");
      return;
    }
    if (form.requestType === "LINK_EXISTING_PARTY" && !form.partyId.trim()) {
      setFieldError("Party ID là bắt buộc khi liên kết Party có sẵn.");
      return;
    }

    const body: Record<string, unknown> = {
      requestType: form.requestType,
      username: form.username.trim(),
      email: form.email.trim(),
      firstName: form.firstName.trim(),
      lastName: form.lastName.trim(),
      dateOfBirth: form.dateOfBirth,
    };
    if (form.requestType === "NEW_CUSTOMER") {
      body.displayName = form.displayName.trim() || `${form.firstName.trim()} ${form.lastName.trim()}`;
    }
    if (form.requestType === "LINK_EXISTING_PARTY") {
      body.partyId = form.partyId.trim();
    }
    if (form.nationalIdHash.trim()) body.nationalIdHash = form.nationalIdHash.trim();
    if (form.note.trim()) body.note = form.note.trim();

    setBusy(true);
    try {
      const response = await fetch("/api/register", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "Accept": "application/json",
          "Idempotency-Key": idempotencyKey,
        },
        body: JSON.stringify(body),
        credentials: "same-origin",
      });

      const payload: unknown = await response.json().catch(() => null);

      if (!response.ok) {
        const problem = parseProblem(payload);
        const legacyError = (payload as { error?: string } | null)?.error;
        const errorToken = problem?.code ?? legacyError ?? "unavailable";
        toastForError(errorToken, problem, {
          "REGISTRATION.DUPLICATE": "Username hoặc email đã được đăng ký",
          "REGISTRATION.RATE_LIMITED": "Bạn đã thử quá nhiều lần. Vui lòng thử lại sau 15 phút.",
          "COMMON.VALIDATION_FAILED": "Thông tin đăng ký không hợp lệ",
          "CONFIGURATION_MISSING": "Đăng ký trực tuyến chưa được bật ở môi trường này. Vui lòng thử lại sau.",
          "INTERNAL.DEPENDENCY_UNAVAILABLE": "Dịch vụ tạm thời không khả dụng, vui lòng thử lại",
          "conflict": "Username hoặc email đã được đăng ký",
          "validation-failed": "Thông tin đăng ký không hợp lệ",
          "unavailable": "Dịch vụ tạm thời không khả dụng, vui lòng thử lại",
        });
        return;
      }

      const data = payload as { requestId?: string; maskedEmail?: string } | null;
      const requestId = data?.requestId;
      if (!requestId) {
        toastForError("invalid_response", undefined, {});
        return;
      }

      const maskedEmail = data?.maskedEmail ?? maskEmail(form.email);
      router.push(`/register/verify?requestId=${encodeURIComponent(requestId)}&email=${encodeURIComponent(maskedEmail)}`);
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="bank-form" onSubmit={(e) => void submit(e)} noValidate>
      <div className="register-grid">
        <label className="full-row">
          Loại yêu cầu
          <select
            value={form.requestType}
            onChange={(e) => update("requestType", e.target.value as RequestType)}
          >
            <option value="NEW_CUSTOMER">Khách hàng mới — tạo hồ sơ và tài khoản đăng nhập</option>
            <option value="LINK_EXISTING_PARTY">Liên kết hồ sơ có sẵn — chỉ tạo tài khoản đăng nhập</option>
          </select>
        </label>

        <label>
          Username <span aria-hidden="true">*</span>
          <input
            autoComplete="username"
            maxLength={80}
            required
            value={form.username}
            onChange={(e) => update("username", e.target.value)}
            placeholder="Ví dụ: nguyen.van.a"
          />
          <small>Chỉ dùng chữ cái, số, dấu chấm, gạch ngang, gạch dưới.</small>
        </label>

        <label>
          Email <span aria-hidden="true">*</span>
          <input
            autoComplete="email"
            maxLength={320}
            required
            type="email"
            value={form.email}
            onChange={(e) => update("email", e.target.value)}
            placeholder="ten@example.com"
          />
          <small>OTP xác nhận sẽ được gửi đến email này.</small>
        </label>

        <label>
          Họ <span aria-hidden="true">*</span>
          <input
            autoComplete="family-name"
            maxLength={120}
            required
            value={form.lastName}
            onChange={(e) => update("lastName", e.target.value)}
          />
        </label>

        <label>
          Tên <span aria-hidden="true">*</span>
          <input
            autoComplete="given-name"
            maxLength={120}
            required
            value={form.firstName}
            onChange={(e) => update("firstName", e.target.value)}
          />
        </label>

        <div className="dob-field">
          <label htmlFor="registration-date-of-birth">
            Ngày sinh <span aria-hidden="true">*</span>
          </label>
          <DateOfBirthPicker
            id="registration-date-of-birth"
            onChange={(value) => update("dateOfBirth", value)}
            value={form.dateOfBirth}
          />
          <small>Người đăng ký phải đủ 15 tuổi (Thông tư 17/2024/TT-NHNN).</small>
        </div>

        {form.requestType === "NEW_CUSTOMER" ? (
          <label>
            Tên hiển thị (tùy chọn)
            <input
              maxLength={200}
              value={form.displayName}
              onChange={(e) => update("displayName", e.target.value)}
              placeholder="Để trống sẽ dùng họ tên đã nhập"
            />
          </label>
        ) : (
          <label>
            Party ID (UUID) <span aria-hidden="true">*</span>
            <input
              autoComplete="off"
              maxLength={36}
              required
              value={form.partyId}
              onChange={(e) => update("partyId", e.target.value)}
              placeholder="UUID của hồ sơ đã có"
            />
            <small>Party phải là INDIVIDUAL và đang hoạt động; backend sẽ kiểm tra.</small>
          </label>
        )}

        <label>
          Mã hash CCCD (tùy chọn)
          <input
            autoComplete="off"
            maxLength={128}
            value={form.nationalIdHash}
            onChange={(e) => update("nationalIdHash", e.target.value)}
            placeholder="Hex hash 32-128 ký tự — không nhập số CCCD gốc"
          />
          <small>Nhập hash đã băm của số giấy tờ; không bao giờ nhập số giấy tờ gốc.</small>
        </label>

        <label className="full-row">
          Ghi chú (tùy chọn)
          <textarea
            maxLength={500}
            rows={3}
            value={form.note}
            onChange={(e) => update("note", e.target.value)}
          />
        </label>
      </div>

      {fieldError ? <p className="field-error" role="alert">{fieldError}</p> : null}

      <div className="form-actions">
        <button className="bank-button" disabled={busy} type="submit">
          {busy ? "Đang gửi…" : "Tiếp tục — Nhận mã OTP qua email"}
        </button>
        <button
          className="bank-button secondary"
          disabled={busy}
          onClick={() => { setForm(EMPTY); setFieldError(null); }}
          type="button"
        >
          Xóa biểu mẫu
        </button>
      </div>
    </form>
  );
}
