"use client";

import Link from "next/link";
import { useEffect, useMemo, useRef, useState } from "react";
import { parseAccounts, parseRetailTransfer, type AccountSummary, type RetailTransfer } from "@corebank/api-contracts";
import { parseProblem, toastForError, type ApiProblem } from "@/lib/api-error";

type SavedBeneficiary = {
  beneficiaryId: string;
  nickname: string;
  beneficiaryType: "INTERNAL" | "INTERBANK";
  destinationReference: string;
};

type FeeQuote = {
  feeAmount: number;
  totalDebitAmount: number;
  maxPerTxnAmount: number;
  maxDailyAmount: number;
  withinPerTxnLimit: boolean;
};

type AccountState =
  | { status: "loading" }
  | { status: "ready"; accounts: AccountSummary[] }
  | { status: "unauthorized" | "forbidden" | "unavailable" | "invalid-response" };

type TransferError =
  | "unauthorized"
  | "forbidden"
  | "not-found"
  | "conflict"
  | "business-rejected"
  | "validation-failed"
  | "configuration-missing"
  | "unavailable"
  | "invalid-response";

type TransferResult =
  | { status: "ok"; transfer: RetailTransfer }
  | { status: TransferError; payload: unknown };

function parseError(status: number, payload: unknown): TransferError {
  if (status === 401) return "unauthorized";
  if (status === 403) return "forbidden";
  if (status === 404) return "not-found";
  if (status === 409) return "conflict";
  if (status === 422) return "business-rejected";
  if (status === 400) return "validation-failed";
  if (status === 502) return "invalid-response";
  if (status === 503 && typeof payload === "object" && payload !== null &&
      "error" in payload && payload.error === "configuration_missing") return "configuration-missing";
  return "unavailable";
}

async function submitRequest(
  method: "POST" | "GET",
  path: string,
  body?: unknown,
  idempotencyKey?: string,
): Promise<TransferResult> {
  const headers = new Headers({ Accept: "application/json" });
  if (body !== undefined) headers.set("Content-Type", "application/json");
  if (idempotencyKey) headers.set("Idempotency-Key", idempotencyKey);
  let response: Response;
  try {
    response = await fetch(path, {
      method,
      headers,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      credentials: "same-origin",
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(12_000),
    });
  } catch (error) {
    if (error instanceof TypeError || (error instanceof DOMException && error.name === "TimeoutError")) {
      return { status: "unavailable", payload: null };
    }
    throw error;
  }
  let payload: unknown = null;
  try {
    payload = await response.json() as unknown;
  } catch (error) {
    if (!(error instanceof SyntaxError)) throw error;
    if (response.ok) return { status: "invalid-response", payload: null };
  }
  if (!response.ok) return { status: parseError(response.status, payload), payload };
  const transfer = parseRetailTransfer(payload);
  return transfer ? { status: "ok", transfer } : { status: "invalid-response", payload: null };
}

function errorCopy(error: TransferError) {
  switch (error) {
    case "unauthorized": return "Phiên đăng nhập hết hạn. Đăng nhập lại để tiếp tục.";
    case "forbidden": return "Bạn chưa được cấp quyền cho tài khoản hoặc chi nhánh xử lý.";
    case "not-found": return "Không tìm thấy giao dịch.";
    case "conflict": return "Yêu cầu không khớp với giao dịch hoặc khóa idempotency hiện có.";
    case "business-rejected": return "Backend từ chối yêu cầu theo quy tắc nghiệp vụ. Kiểm tra tài khoản và thông tin rồi liên hệ ngân hàng nếu cần.";
    case "validation-failed": return "Thông tin chuyển tiền không hợp lệ.";
    case "configuration-missing": return "Transfer Service hoặc chi nhánh xử lý chưa được cấu hình.";
    case "unavailable": return "Chưa nhận được kết quả xác nhận. Không tạo giao dịch mới; thử lại đúng yêu cầu để dùng lại cùng khóa.";
    case "invalid-response": return "Không thể xác nhận phản hồi từ Transfer Service. Hãy kiểm tra trạng thái trước khi gửi yêu cầu khác.";
  }
}

function transferStatus(status: RetailTransfer["status"]) {
  switch (status) {
    case "ACCEPTED":
      return { title: "Yêu cầu đã được tiếp nhận", detail: "Transfer Service đã tiếp nhận yêu cầu; kết quả cuối cùng chưa được xác nhận.", tone: "warning" as const };
    case "PROCESSING":
      return { title: "Đang xác minh kết quả", detail: "Giao dịch chưa được xác nhận hoàn tất. Đừng gửi lại thành một giao dịch mới.", tone: "warning" as const };
    case "SETTLED":
      return { title: "Chuyển tiền hoàn tất", detail: "Transfer Service xác nhận giao dịch đã hoàn tất.", tone: "success" as const };
    case "FAILED":
      return { title: "Chuyển tiền không hoàn tất", detail: "Transfer Service xác nhận yêu cầu không được hoàn tất.", tone: "danger" as const };
  }
  throw new TypeError("Unsupported transfer status.");
}

export function RetailTransferForm({
  signInAgainAction,
}: {
  signInAgainAction: () => Promise<void>;
}) {
  const [accounts, setAccounts] = useState<AccountState>({ status: "loading" });
  const [beneficiaries, setBeneficiaries] = useState<SavedBeneficiary[]>([]);
  const [feeQuote, setFeeQuote] = useState<FeeQuote | null>(null);
  const [sourceId, setSourceId] = useState("");
  const [destinationId, setDestinationId] = useState("");
  const [amount, setAmount] = useState("");
  const [reviewing, setReviewing] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<{ code: TransferError; problem: ApiProblem | undefined } | null>(null);
  const [transfer, setTransfer] = useState<RetailTransfer | null>(null);
  const [attempt, setAttempt] = useState(0);
  const idempotency = useRef<{ fingerprint: string; key: string } | null>(null);
  const STORAGE_KEY = "cb:pending-internal-transfer";

  useEffect(() => {
    try {
      const saved = window.sessionStorage.getItem(STORAGE_KEY);
      if (saved) {
        const parsed = JSON.parse(saved) as { fingerprint?: string; key?: string };
        if (typeof parsed.fingerprint === "string" && typeof parsed.key === "string") {
          idempotency.current = { fingerprint: parsed.fingerprint, key: parsed.key };
        }
      }
    } catch {
      // sessionStorage may be unavailable.
    }
  }, []);

  useEffect(() => {
    let active = true;
    void fetch("/api/accounts", { headers: { Accept: "application/json" }, cache: "no-store" })
      .then(async (response) => {
        if (response.status === 401) return { status: "unauthorized" } as const;
        if (response.status === 403) return { status: "forbidden" } as const;
        if (!response.ok) return { status: "unavailable" } as const;
        const payload: unknown = await response.json();
        const parsed = parseAccounts(payload);
        return parsed ? { status: "ready", accounts: parsed } as const : { status: "invalid-response" } as const;
      })
      .catch((cause: unknown) => {
        if (cause instanceof TypeError) return { status: "unavailable" } as const;
        throw cause;
      })
      .then((result) => { if (active) setAccounts(result); });
    return () => { active = false; };
  }, [attempt]);

  useEffect(() => {
    let active = true;
    void fetch("/api/beneficiaries", { headers: { Accept: "application/json" }, cache: "no-store" })
      .then(async (response) => {
        if (!active || !response.ok) return;
        const data = (await response.json()) as { items?: SavedBeneficiary[] };
        if (active && Array.isArray(data.items)) {
          setBeneficiaries(data.items.filter((item) => item.beneficiaryType === "INTERNAL"));
        }
      })
      .catch(() => {
        // Non-blocking helper data; regular account dropdown still works.
      });
    return () => { active = false; };
  }, []);

  const eligible = useMemo(
    () => accounts.status === "ready"
      ? accounts.accounts.filter((account) => account.status === "ACTIVE" && account.currency === "VND")
      : [],
    [accounts],
  );
  const matchingBeneficiaries = useMemo(() => {
    const eligibleIds = new Set(eligible.map((account) => account.accountId));
    return beneficiaries.filter(
      (item) => eligibleIds.has(item.destinationReference) && item.destinationReference !== sourceId,
    );
  }, [beneficiaries, eligible, sourceId]);
  const source = eligible.find((account) => account.accountId === sourceId);
  const destination = eligible.find((account) => account.accountId === destinationId);
  const validAmount = /^(?:0|[1-9]\d{0,16})(?:\.\d{1,2})?$/.test(amount) &&
    BigInt((amount || "0").replace(".", "")) > 0n;
  const valid = Boolean(source && destination && sourceId !== destinationId && validAmount);

  useEffect(() => {
    if (!reviewing || !validAmount) return;
    let active = true;
    const query = new URLSearchParams({ operationType: "INTERNAL", amount }).toString();
    void fetch(`/api/transfers/policies/quote?${query}`, { cache: "no-store" })
      .then(async (response) => {
        if (!active || !response.ok) return;
        const data = (await response.json()) as FeeQuote;
        if (active && typeof data.feeAmount === "number") setFeeQuote(data);
      })
      .catch(() => {
        // Non-blocking fee quote preview; backend enforces limit on submit.
      });
    return () => { active = false; };
  }, [reviewing, validAmount, amount]);
  const accountLabel = (account: AccountSummary) => `${account.maskedAccountNumber} · ${account.accountType} · ${account.currency}`;

  async function sendTransfer() {
    if (!valid || busy || !source || !destination) return;
    const body = { sourceAccountId: sourceId, destinationAccountId: destinationId, amount };
    const fingerprint = JSON.stringify(body);
    if (idempotency.current?.fingerprint !== fingerprint) {
      idempotency.current = { fingerprint, key: crypto.randomUUID() };
      try {
        window.sessionStorage.setItem(STORAGE_KEY, JSON.stringify(idempotency.current));
      } catch {
        // Ignore storage errors.
      }
    }
    setBusy(true);
    setError(null);
    try {
      const result = await submitRequest("POST", "/api/transfers/internal", body, idempotency.current.key);
      if (result.status === "ok") {
        setTransfer(result.transfer);
        setReviewing(false);
        if (result.transfer.status === "SETTLED" || result.transfer.status === "FAILED") {
          try { window.sessionStorage.removeItem(STORAGE_KEY); } catch { /* ignore */ }
        }
      } else {
        const problem = parseProblem(result.payload);
        toastForError(result.status, problem, {
          "business-rejected": "Chuyển khoản thất bại",
          "validation-failed": "Thông tin chuyển khoản không hợp lệ",
        });
        setError({ code: result.status, problem });
      }
    } finally {
      setBusy(false);
    }
  }

  async function reconcile() {
    if (!transfer || busy) return;
    setBusy(true);
    setError(null);
    try {
      const result = await submitRequest(
        "POST",
        `/api/transfers/internal/${transfer.transferId}/reconcile`,
      );
      if (result.status === "ok") setTransfer(result.transfer);
      else {
        const problem = parseProblem(result.payload);
        toastForError(result.status, problem, {
          "business-rejected": "Chuyển khoản thất bại",
          "validation-failed": "Thông tin chuyển khoản không hợp lệ",
        });
        setError({ code: result.status, problem });
      }
    } finally {
      setBusy(false);
    }
  }

  if (accounts.status === "loading") {
    return <section className="bank-panel state-box" role="status">Đang tải tài khoản đủ điều kiện…</section>;
  }
  if (accounts.status !== "ready") {
    const copy = accounts.status === "unauthorized"
      ? "Phiên đăng nhập hết hạn. Đăng nhập lại để tải tài khoản."
      : accounts.status === "forbidden"
        ? "Identity chưa cấp quyền xem tài khoản."
        : accounts.status === "invalid-response"
          ? "Account Service trả dữ liệu không hợp lệ."
          : "Account Service chưa khả dụng.";
    return (
      <section className="bank-panel state-box error" role="alert">
        <strong>Không thể chọn tài khoản</strong>
        <p>{copy}</p>
        {accounts.status === "unauthorized" ? (
          <form action={signInAgainAction}><button className="bank-button secondary" type="submit">Đăng nhập lại</button></form>
        ) : (
          <button className="bank-button secondary" onClick={() => { setAccounts({ status: "loading" }); setAttempt((value) => value + 1); }} type="button">Thử lại</button>
        )}
      </section>
    );
  }

  if (transfer) {
    const presentation = transferStatus(transfer.status);
    return (
      <section className="bank-panel">
        <div className={`transfer-result status-${presentation.tone}`} aria-live="polite">
          <p className="eyebrow">TRẠNG THÁI TỪ TRANSFER SERVICE</p>
          <h2>{presentation.title}</h2>
          <p>{presentation.detail}</p>
          <dl className="review-grid">
            <div><dt>Số tiền</dt><dd>{amount} VND</dd></div>
            <div><dt>Trạng thái</dt><dd>{transfer.status}</dd></div>
            <div><dt>Mã chuyển tiền</dt><dd><code>{transfer.transferId}</code></dd></div>
            <div><dt>Mã giao dịch</dt><dd><code>{transfer.transactionId}</code></dd></div>
          </dl>
          {error ? <div className="state-box error" role="alert">{errorCopy(error.code)}</div> : null}
          <div className="inline-actions">
            {transfer.status === "PROCESSING" || transfer.status === "ACCEPTED" ? (
              <button className="bank-button" disabled={busy} onClick={() => void reconcile()} type="button">
                {busy ? "Đang kiểm tra…" : "Kiểm tra lại trạng thái"}
              </button>
            ) : null}
            <button className="bank-button secondary" type="button" onClick={() => {
              setTransfer(null);
              setError(null);
              setSourceId("");
              setDestinationId("");
              setAmount("");
              setReviewing(false);
              idempotency.current = null;
            }}>Tạo yêu cầu khác</button>
          </div>
        </div>
      </section>
    );
  }

  if (eligible.length < 2) {
    return (
      <section className="bank-panel state-box">
        <strong>Chưa đủ tài khoản đủ điều kiện</strong>
        <p>Cần hai tài khoản VND đang hoạt động thuộc hồ sơ của bạn. Transfer Service vẫn xác thực quyền và trạng thái tài khoản.</p>
      </section>
    );
  }

  return (
    <section className="bank-panel" aria-live="polite">
      {reviewing ? (
        <>
          <div className="panel-heading"><h2>Xác nhận thông tin</h2><span>Bước 2 / 2</span></div>
          <dl className="review-grid">
            <div><dt>Tài khoản nguồn</dt><dd>{source ? accountLabel(source) : "—"}</dd></div>
            <div><dt>Tài khoản nhận</dt><dd>{destination ? accountLabel(destination) : "—"}</dd></div>
            <div><dt>Số tiền</dt><dd>{amount} VND</dd></div>
            <div>
              <dt>Phí giao dịch (ước tính)</dt>
              <dd>{feeQuote ? `${new Intl.NumberFormat("vi-VN").format(feeQuote.feeAmount)} VND` : "0 VND (nội bộ miễn phí)"}</dd>
            </div>
            {feeQuote && !feeQuote.withinPerTxnLimit ? (
              <div><dt>Cảnh báo hạn mức</dt><dd className="amount-error">{`Vượt hạn mức ${new Intl.NumberFormat("vi-VN").format(feeQuote.maxPerTxnAmount)} VND/lần`}</dd></div>
            ) : null}
          </dl>
          {error ? (
            <div className="state-box error" role="alert">
              <strong>Không thể xác nhận yêu cầu</strong>
              <p>{errorCopy(error.code)}</p>
              {error.code === "unauthorized" ? <form action={signInAgainAction}><button className="bank-button secondary" type="submit">Đăng nhập lại</button></form> : null}
            </div>
          ) : null}
          <div className="panel-heading">
            <button className="bank-button secondary" disabled={busy} onClick={() => { setReviewing(false); setError(null); }} type="button">Quay lại chỉnh sửa</button>
            {error?.problem?.retryable !== false ? (
              <button className="bank-button" disabled={busy} onClick={() => void sendTransfer()} type="button">
                {busy ? "Đang gửi…" : error?.code === "unavailable" || error?.code === "invalid-response" ? "Gửi lại cùng yêu cầu" : "Xác nhận chuyển tiền"}
              </button>
            ) : null}
          </div>
        </>
      ) : (
        <>
          <div className="panel-heading"><h2>Nhập thông tin chuyển tiền</h2><span>Bước 1 / 2</span></div>
          <form className="bank-form" onSubmit={(event) => {
            event.preventDefault();
            if (valid) { setReviewing(true); setError(null); }
          }}>
            <label>
              Tài khoản nguồn
              <select required value={sourceId} onChange={(event) => {
                setSourceId(event.target.value);
                if (event.target.value === destinationId) setDestinationId("");
              }}>
                <option value="">Chọn tài khoản nguồn</option>
                {eligible.map((account) => <option key={account.accountId} value={account.accountId}>{accountLabel(account)}</option>)}
              </select>
            </label>
            {matchingBeneficiaries.length > 0 ? (
              <label>
                Chọn nhanh từ danh bạ thụ hưởng
                <select
                  value={matchingBeneficiaries.some((item) => item.destinationReference === destinationId) ? destinationId : ""}
                  onChange={(event) => {
                    if (event.target.value) setDestinationId(event.target.value);
                  }}
                >
                  <option value="">— Chọn thụ hưởng đã lưu —</option>
                  {matchingBeneficiaries.map((item) => (
                    <option key={item.beneficiaryId} value={item.destinationReference}>
                      {item.nickname} ({item.destinationReference.slice(0, 8)}…)
                    </option>
                  ))}
                </select>
                <small><Link href="/beneficiaries">Quản lý danh bạ thụ hưởng</Link></small>
              </label>
            ) : (
              <p className="muted-note" style={{ margin: 0 }}>
                Mẹo: lưu tài khoản thường dùng tại <Link href="/beneficiaries">Danh bạ thụ hưởng</Link> để chọn nhanh.
              </p>
            )}
            <label>
              Tài khoản nhận
              <select required value={destinationId} onChange={(event) => setDestinationId(event.target.value)}>
                <option value="">Chọn tài khoản nhận</option>
                {eligible.filter((account) => account.accountId !== sourceId).map((account) => (
                  <option key={account.accountId} value={account.accountId}>{accountLabel(account)}</option>
                ))}
              </select>
            </label>
            <label>
              Số tiền (VND)
              <input
                autoComplete="off"
                inputMode="decimal"
                value={amount}
                onChange={(event) => setAmount(event.target.value)}
                placeholder="Ví dụ: 250000"
                aria-describedby="transfer-amount-help"
                required
              />
              <small id="transfer-amount-help">Số tiền dương, tối đa 2 chữ số thập phân. Không nhập dấu phân cách hàng nghìn.</small>
            </label>
            {amount && !validAmount ? <p className="amount-error" role="alert">Số tiền không hợp lệ.</p> : null}
            <div className="form-actions">
              <button className="bank-button" disabled={!valid} type="submit">Xem lại giao dịch</button>
            </div>
          </form>
        </>
      )}
      <p className="muted-note" style={{ padding: "0 22px 18px" }}>
        Nếu kết nối gián đoạn, giao dịch có thể đang được xử lý. Hãy kiểm tra trạng thái hoặc gửi lại cùng yêu cầu; không tạo giao dịch mới để thay thế.
      </p>
    </section>
  );
}
