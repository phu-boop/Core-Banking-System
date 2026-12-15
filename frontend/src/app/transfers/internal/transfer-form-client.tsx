"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import {
  isValidVndAmount,
  requestTransferProxy,
  type RetailTransferRecord,
  type TransferApiResult,
} from "@/lib/transfer-api-core.mjs";
import { requestAccountProxy } from "@/lib/account-api-core.mjs";
import {
  getTransferErrorPresentation,
  getTransferStatusPresentation,
  transferPayloadKey,
  type TransferErrorState,
} from "@/lib/transfer-presentation.mjs";

type AccountSummary = {
  accountId: string;
  maskedAccountNumber: string;
  accountType: string;
  currency: string;
  status: "ACTIVE" | "BLOCKED" | "CLOSED";
};

type AccountLookup =
  | { status: "loading" }
  | { status: "authenticated"; accounts: AccountSummary[] }
  | { status: "unauthorized" | "forbidden" | "configuration-missing" | "unavailable" | "invalid-response" };

type TransferPayload = {
  sourceAccountId: string;
  destinationAccountId: string;
  amount: string;
};

function accountLabel(account: AccountSummary) {
  return `${account.accountType} · ${account.maskedAccountNumber} · ${account.currency}`;
}

function accountErrorMessage(status: Exclude<AccountLookup["status"], "loading" | "authenticated">) {
  switch (status) {
    case "unauthorized":
      return "Phiên đăng nhập hết hạn. Đăng nhập lại để tải tài khoản.";
    case "forbidden":
      return "Identity chưa cấp quyền xem tài khoản của bạn.";
    case "configuration-missing":
      return "Frontend chưa cấu hình Account API.";
    case "invalid-response":
      return "Account Service trả dữ liệu không hợp lệ.";
    case "unavailable":
      return "Không thể tải danh sách tài khoản lúc này.";
    default: {
      const exhaustiveCheck: never = status;
      throw new Error(`Unsupported Account API state: ${exhaustiveCheck}`);
    }
  }
}

function errorState(result: Exclude<TransferApiResult, { status: "ok" }>["status"]): TransferErrorState {
  return result;
}

function TransferReferences({ transfer }: { transfer: RetailTransferRecord }) {
  return (
    <dl className="transfer-references">
      <div>
        <dt>Mã chuyển tiền</dt>
        <dd><code>{transfer.transferId}</code></dd>
      </div>
      <div>
        <dt>Mã giao dịch</dt>
        <dd><code>{transfer.transactionId}</code></dd>
      </div>
      {transfer.ledgerJournalId ? (
        <div>
          <dt>Mã Ledger journal</dt>
          <dd><code>{transfer.ledgerJournalId}</code></dd>
        </div>
      ) : null}
    </dl>
  );
}

export function RetailTransferForm({
  signInAgainAction,
}: {
  signInAgainAction: () => Promise<void>;
}) {
  const [accounts, setAccounts] = useState<AccountLookup>({ status: "loading" });
  const [accountAttempt, setAccountAttempt] = useState(0);
  const [sourceAccountId, setSourceAccountId] = useState("");
  const [destinationAccountId, setDestinationAccountId] = useState("");
  const [amount, setAmount] = useState("");
  const [reviewing, setReviewing] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [reconciling, setReconciling] = useState(false);
  const [transfer, setTransfer] = useState<RetailTransferRecord | null>(null);
  const [submittedAmount, setSubmittedAmount] = useState("");
  const [transferError, setTransferError] = useState<TransferErrorState | null>(null);
  const [reconcileError, setReconcileError] = useState<TransferErrorState | null>(null);
  const idempotencyRef = useRef<{ fingerprint: string; key: string } | null>(null);
  const automaticReconcileRef = useRef({ transferId: "", attempts: 0 });
  const [pollSequence, setPollSequence] = useState(0);

  useEffect(() => {
    let active = true;
    void requestAccountProxy().then((result) => {
      if (active) {
        setAccounts(result);
      }
    });
    return () => {
      active = false;
    };
  }, [accountAttempt]);

  useEffect(() => {
    if (!transfer || transfer.status !== "PROCESSING") {
      return;
    }
    let active = true;
    if (automaticReconcileRef.current.transferId !== transfer.transferId) {
      automaticReconcileRef.current = { transferId: transfer.transferId, attempts: 0 };
    }
    if (automaticReconcileRef.current.attempts >= 3) {
      return;
    }

    const transferId = transfer.transferId;
    const timer = setTimeout(async () => {
      automaticReconcileRef.current.attempts += 1;
      const result = await requestTransferProxy(fetch, {
        method: "POST",
        transferId,
      });
      if (!active) {
        return;
      }
      if (result.status === "ok") {
        setTransfer(result.transfer);
        if (
          result.transfer.status === "PROCESSING" &&
          automaticReconcileRef.current.attempts < 3
        ) {
          setPollSequence((current) => current + 1);
        }
      } else {
        setReconcileError(errorState(result.status));
      }
    }, 5000);

    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [pollSequence, transfer]);

  const activeAccounts = useMemo(
    () => accounts.status === "authenticated"
      ? accounts.accounts.filter((account) => account.status === "ACTIVE")
      : [],
    [accounts],
  );
  const eligibleAccounts = activeAccounts.filter((account) => account.currency === "VND");
  const selectedSource = eligibleAccounts.find((account) => account.accountId === sourceAccountId);
  const selectedDestination = eligibleAccounts.find(
    (account) => account.accountId === destinationAccountId,
  );
  const amountValid = isValidVndAmount(amount.trim());
  const formValid = Boolean(
    selectedSource &&
    selectedDestination &&
    sourceAccountId !== destinationAccountId &&
    selectedSource.currency === "VND" &&
    selectedDestination.currency === "VND" &&
    amountValid,
  );
  const payload: TransferPayload = {
    sourceAccountId,
    destinationAccountId,
    amount: amount.trim(),
  };

  function retryAccountLoad() {
    setAccounts({ status: "loading" });
    setAccountAttempt((current) => current + 1);
  }

  async function submitTransfer() {
    if (!formValid || submitting) {
      return;
    }
    const key = transferPayloadKey(payload, idempotencyRef.current);
    idempotencyRef.current = key;
    setSubmitting(true);
    setTransferError(null);
    setSubmittedAmount(payload.amount);
    try {
      const result = await requestTransferProxy(fetch, {
        method: "POST",
        body: payload,
        idempotencyKey: key.key,
      });
      if (result.status === "ok") {
        setTransfer(result.transfer);
        setReviewing(false);
      } else {
        setTransferError(errorState(result.status));
      }
    } finally {
      setSubmitting(false);
    }
  }

  async function reconcileTransfer() {
    if (!transfer || reconciling) {
      return;
    }
    setReconciling(true);
    setReconcileError(null);
    try {
      const result = await requestTransferProxy(fetch, {
        method: "POST",
        transferId: transfer.transferId,
      });
      if (result.status === "ok") {
        setTransfer(result.transfer);
      } else {
        setReconcileError(errorState(result.status));
      }
    } finally {
      setReconciling(false);
    }
  }

  function startNewTransfer() {
    setTransfer(null);
    setTransferError(null);
    setReconcileError(null);
    setReviewing(false);
    setSourceAccountId("");
    setDestinationAccountId("");
    setAmount("");
    idempotencyRef.current = null;
  }

  if (accounts.status === "loading") {
    return (
      <section className="panel transfer-panel" aria-live="polite">
        <p role="status">Đang tải tài khoản của bạn…</p>
      </section>
    );
  }

  if (accounts.status !== "authenticated") {
    return (
      <section className="panel transfer-panel transfer-message transfer-message-error" role="status">
        <strong>Không thể chọn tài khoản</strong>
        <p>{accountErrorMessage(accounts.status)}</p>
        {accounts.status === "unauthorized" ? (
          <form action={signInAgainAction}>
            <button className="button button-secondary" type="submit">Đăng nhập lại</button>
          </form>
        ) : null}
        {accounts.status === "unavailable" || accounts.status === "invalid-response" ? (
          <button
            className="button button-secondary"
            onClick={retryAccountLoad}
            type="button"
          >
            Thử tải lại
          </button>
        ) : null}
      </section>
    );
  }

  if (transfer) {
    const presentation = getTransferStatusPresentation(transfer.status);
    return (
      <section className="panel transfer-panel" aria-live="polite">
        <div className={`transfer-result ${presentation.className}`}>
          <span className="eyebrow">TRẠNG THÁI TỪ TRANSFER SERVICE</span>
          <h2>{presentation.title}</h2>
          <p>{presentation.detail}</p>
          <dl className="transfer-result-summary">
            <div>
              <dt>Số tiền</dt>
              <dd>{submittedAmount} VND</dd>
            </div>
            <div>
              <dt>Trạng thái</dt>
              <dd>{transfer.status}</dd>
            </div>
          </dl>
          {transfer.status === "PROCESSING" ? (
            <p className="transfer-poll-note" role="status">
              Hệ thống sẽ tự kiểm tra tối đa 3 lần, cách nhau 5 giây. Bạn cũng có thể chủ động kiểm tra lại.
            </p>
          ) : null}
          <TransferReferences transfer={transfer} />
          {reconcileError ? (
            <div className="transfer-inline-error" role="alert">
              <p>{getTransferErrorPresentation(reconcileError).detail}</p>
              {reconcileError === "unauthorized" ? (
                <form action={signInAgainAction}>
                  <button className="button button-secondary" type="submit">Đăng nhập lại</button>
                </form>
              ) : null}
            </div>
          ) : null}
          <div className="transfer-actions">
            {presentation.reconcile ? (
              <button
                className="button button-primary"
                disabled={reconciling}
                onClick={reconcileTransfer}
                type="button"
              >
                {reconciling ? "Đang kiểm tra…" : "Kiểm tra lại trạng thái"}
              </button>
            ) : null}
            {presentation.terminal ? (
              <button className="button button-secondary" onClick={startNewTransfer} type="button">
                Tạo giao dịch khác
              </button>
            ) : null}
          </div>
        </div>
      </section>
    );
  }

  const errorPresentation = transferError
    ? getTransferErrorPresentation(transferError)
    : null;

  return (
    <section className="panel transfer-panel">
      {eligibleAccounts.length < 2 ? (
        <div className="transfer-message transfer-message-info" role="status">
          <strong>Chưa đủ tài khoản để chuyển tiền nội bộ</strong>
          <p>
            Cần ít nhất hai tài khoản VND đang hoạt động thuộc hồ sơ của bạn.
            Tài khoản không hoạt động hoặc dùng tiền tệ khác không thể chọn.
          </p>
        </div>
      ) : reviewing ? (
        <>
          <div className="transfer-step-heading">
            <span className="eyebrow">BƯỚC 2 / 2</span>
            <h2>Xác nhận thông tin</h2>
            <p>Kiểm tra kỹ trước khi gửi yêu cầu. Giao dịch chỉ hoàn tất sau khi Ledger xác nhận.</p>
          </div>
          <dl className="transfer-review">
            <div>
              <dt>Tài khoản nguồn</dt>
              <dd>{selectedSource ? accountLabel(selectedSource) : "—"}</dd>
            </div>
            <div>
              <dt>Tài khoản nhận</dt>
              <dd>{selectedDestination ? accountLabel(selectedDestination) : "—"}</dd>
            </div>
            <div>
              <dt>Số tiền</dt>
              <dd>{amount.trim()} VND</dd>
            </div>
          </dl>
          {errorPresentation ? (
            <div className="transfer-message transfer-message-error" role="alert">
              <strong>{errorPresentation.title}</strong>
              <p>{errorPresentation.detail}</p>
              {transferError === "unauthorized" ? (
                <form action={signInAgainAction}>
                  <button className="button button-secondary" type="submit">Đăng nhập lại</button>
                </form>
              ) : null}
            </div>
          ) : null}
          <div className="transfer-actions">
            <button
              className="button button-secondary"
              disabled={submitting}
              onClick={() => {
                setReviewing(false);
                setTransferError(null);
              }}
              type="button"
            >
              Quay lại chỉnh sửa
            </button>
            <button
              className="button button-primary"
              disabled={submitting}
              onClick={submitTransfer}
              type="button"
            >
              {submitting ? "Đang gửi…" : errorPresentation?.retry ? "Gửi lại cùng yêu cầu" : "Xác nhận chuyển tiền"}
            </button>
          </div>
        </>
      ) : (
        <>
          <div className="transfer-step-heading">
            <span className="eyebrow">BƯỚC 1 / 2</span>
            <h2>Nhập thông tin chuyển tiền</h2>
            <p>Chỉ có thể chuyển giữa các tài khoản VND đang hoạt động thuộc hồ sơ của bạn.</p>
          </div>
          <form
            className="transfer-form"
            onSubmit={(event) => {
              event.preventDefault();
              if (formValid) {
                setReviewing(true);
                setTransferError(null);
              }
            }}
          >
            <label>
              <span>Tài khoản nguồn</span>
              <select
                autoComplete="off"
                onChange={(event) => {
                  setSourceAccountId(event.target.value);
                  if (event.target.value === destinationAccountId) {
                    setDestinationAccountId("");
                  }
                }}
                required
                value={sourceAccountId}
              >
                <option value="">Chọn tài khoản nguồn</option>
                {eligibleAccounts.map((account) => (
                  <option key={account.accountId} value={account.accountId}>
                    {accountLabel(account)}
                  </option>
                ))}
              </select>
            </label>
            <label>
              <span>Tài khoản nhận</span>
              <select
                autoComplete="off"
                onChange={(event) => setDestinationAccountId(event.target.value)}
                required
                value={destinationAccountId}
              >
                <option value="">Chọn tài khoản nhận</option>
                {eligibleAccounts
                  .filter((account) => account.accountId !== sourceAccountId)
                  .map((account) => (
                    <option key={account.accountId} value={account.accountId}>
                      {accountLabel(account)}
                    </option>
                  ))}
              </select>
            </label>
            <label>
              <span>Số tiền (VND)</span>
              <input
                autoComplete="off"
                inputMode="decimal"
                onChange={(event) => setAmount(event.target.value)}
                placeholder="Ví dụ: 250000"
                required
                type="text"
                value={amount}
                aria-describedby="transfer-amount-help"
              />
              <small id="transfer-amount-help">
                Nhập số tiền dương, tối đa 2 chữ số thập phân. Không nhập dấu phân cách hàng nghìn.
              </small>
            </label>
            {amount.length > 0 && !amountValid ? (
              <p className="transfer-inline-error" role="alert">
                Số tiền phải lớn hơn 0 và có tối đa 2 chữ số thập phân.
              </p>
            ) : null}
            {selectedSource && selectedSource.currency !== "VND" ? (
              <p className="transfer-inline-error" role="alert">Tài khoản nguồn phải dùng VND.</p>
            ) : null}
            {selectedDestination && selectedDestination.currency !== "VND" ? (
              <p className="transfer-inline-error" role="alert">Tài khoản nhận phải dùng VND.</p>
            ) : null}
            <div className="transfer-actions">
              <button className="button button-primary" disabled={!formValid} type="submit">
                Xem lại giao dịch
              </button>
            </div>
          </form>
        </>
      )}
      <p className="transfer-disclaimer">
        Đây là luồng chuyển tiền nội bộ thử nghiệm. Không hiển thị số dư, phí hoặc trạng thái
        chưa được backend xác nhận.
      </p>
    </section>
  );
}
