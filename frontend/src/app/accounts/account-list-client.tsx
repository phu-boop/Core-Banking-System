"use client";

import { useEffect, useState } from "react";
import {
  formatPostedBalance,
  requestAccountBalanceProxy,
  requestAccountProxy,
  type AccountBalanceLookup,
  type AccountLookup,
} from "@/lib/account-api-core.mjs";

type AccountListResult = AccountLookup | { status: "loading" };

type AccountListClientProps = {
  signInAgainAction: () => Promise<void>;
};

type AccountBalanceResult = AccountBalanceLookup | { status: "loading" };

function accountMessage(result: Exclude<AccountListResult, { status: "authenticated" } | { status: "loading" }>) {
  switch (result.status) {
    case "forbidden":
      return {
        title: "Bạn chưa được cấp quyền xem tài khoản",
        detail:
          "Hồ sơ Identity chưa có quyền account:read trong phạm vi Party của bạn. Vui lòng liên hệ quản trị viên.",
        className: "directory-warning",
        retry: false,
        signInAgain: false,
      };
    case "unauthorized":
      return {
        title: "Phiên đăng nhập cần được làm mới",
        detail: "Access token không hợp lệ hoặc đã hết hạn. Hãy đăng nhập lại để tiếp tục.",
        className: "directory-warning",
        retry: false,
        signInAgain: true,
      };
    case "configuration-missing":
      return {
        title: "Thiếu cấu hình Account API",
        detail: "Chưa cấu hình ACCOUNT_API_BASE_URL cho frontend.",
        className: "directory-error",
        retry: false,
        signInAgain: false,
      };
    case "unavailable":
      return {
        title: "Dịch vụ tài khoản chưa khả dụng",
        detail: "Không thể tải danh sách tài khoản lúc này. Hãy thử lại sau.",
        className: "directory-error",
        retry: true,
        signInAgain: false,
      };
    case "invalid-response":
      return {
        title: "Phản hồi tài khoản không hợp lệ",
        detail: "Không thể xác nhận dữ liệu từ Account Service. Hãy thử tải lại.",
        className: "directory-error",
        retry: true,
        signInAgain: false,
      };
    default: {
      const exhaustiveCheck: never = result;
      throw new Error(`Unsupported Account API state: ${exhaustiveCheck}`);
    }
  }
}

function statusLabel(status: "ACTIVE" | "BLOCKED" | "CLOSED") {
  switch (status) {
    case "ACTIVE":
      return "Đang hoạt động";
    case "BLOCKED":
      return "Đã khóa";
    case "CLOSED":
      return "Đã đóng";
    default: {
      const exhaustiveCheck: never = status;
      throw new Error(`Unsupported account status: ${exhaustiveCheck}`);
    }
  }
}

function balanceError(result: Exclude<AccountBalanceResult, { status: "loaded" } | { status: "loading" }>) {
  switch (result.status) {
    case "unauthorized":
      return "Phiên đăng nhập cần được làm mới.";
    case "forbidden":
      return "Bạn chưa được cấp quyền xem số dư tài khoản này.";
    case "not-found":
      return "Không tìm thấy tài khoản.";
    case "configuration-missing":
      return "Chưa cấu hình Account API cho số dư.";
    case "invalid-response":
      return "Account Service trả về dữ liệu số dư không hợp lệ.";
    case "unavailable":
      return "Chưa tải được số dư Ledger.";
    default: {
      const exhaustiveCheck: never = result;
      throw new Error(`Unsupported Account balance state: ${exhaustiveCheck}`);
    }
  }
}

function AccountBalanceCell({
  accountId,
  currency,
  signInAgainAction,
}: {
  accountId: string;
  currency: string;
  signInAgainAction: () => Promise<void>;
}) {
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState<AccountBalanceResult>({ status: "loading" });

  useEffect(() => {
    let active = true;
    void requestAccountBalanceProxy(accountId, currency).then((outcome) => {
      if (active) {
        setResult(outcome);
      }
    });
    return () => {
      active = false;
    };
  }, [accountId, attempt, currency]);

  if (result.status === "loading") {
    return <span className="account-balance-state" role="status">Đang tải…</span>;
  }

  if (result.status === "loaded") {
    return (
      <div className="account-balance-value" aria-live="polite">
        <strong>{formatPostedBalance(result.balance.postedBalance, result.balance.currency)}</strong>
        <time dateTime={result.balance.asOf}>
          Ledger · cập nhật {new Date(result.balance.asOf).toLocaleString("vi-VN")}
        </time>
      </div>
    );
  }

  return (
    <div className="account-balance-error" role="status">
      <span>{balanceError(result)}</span>
      {result.status === "unauthorized" ? (
        <form action={signInAgainAction}>
          <button className="link-button" type="submit">Đăng nhập lại</button>
        </form>
      ) : result.status === "forbidden" || result.status === "not-found" ? null : (
        <button
          className="link-button"
          onClick={() => {
            setResult({ status: "loading" });
            setAttempt((current) => current + 1);
          }}
          type="button"
        >
          Thử lại
        </button>
      )}
    </div>
  );
}

export function AccountListClient({ signInAgainAction }: AccountListClientProps) {
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState<AccountListResult>({ status: "loading" });

  useEffect(() => {
    let active = true;
    void requestAccountProxy().then((outcome) => {
      if (active) {
        setResult(outcome);
      }
    });
    return () => {
      active = false;
    };
  }, [attempt]);

  if (result.status === "loading") {
    return (
      <section className="panel directory-results account-list" aria-live="polite">
        <div className="account-list-empty" role="status">Danh sách tài khoản đang tải…</div>
      </section>
    );
  }

  if (result.status !== "authenticated") {
    const message = accountMessage(result);
    return (
      <section className={`directory-message ${message.className}`} role="status">
        <strong>{message.title}</strong>
        <p>{message.detail}</p>
        {message.retry ? (
          <div className="account-retry">
            <button
              className="button button-secondary"
              onClick={() => {
                setResult({ status: "loading" });
                setAttempt((current) => current + 1);
              }}
              type="button"
            >
              Thử tải lại
            </button>
          </div>
        ) : null}
        {message.signInAgain ? (
          <form className="account-retry" action={signInAgainAction}>
            <button className="button button-secondary" type="submit">Đăng nhập lại</button>
          </form>
        ) : null}
      </section>
    );
  }

  const accounts = result.accounts;
  return (
    <section className="panel directory-results account-list" aria-labelledby="account-list-title">
      <div className="panel-heading">
        <div>
          <p className="eyebrow">ACCOUNT SERVICE</p>
          <h2 id="account-list-title">Danh sách tài khoản</h2>
        </div>
        <span className="directory-page-count">
          {accounts.length === 1 ? "1 tài khoản" : `${accounts.length} tài khoản`}
        </span>
      </div>
      {accounts.length === 0 ? (
        <div className="account-list-empty" role="status">
          <strong>Bạn chưa có tài khoản</strong>
          <p>Tài khoản sẽ xuất hiện tại đây sau khi được liên kết với hồ sơ của bạn.</p>
        </div>
      ) : (
        <div className="directory-table-scroll">
          <table className="directory-table account-list-table">
            <thead>
              <tr>
                <th scope="col">SỐ TÀI KHOẢN</th>
                <th scope="col">LOẠI TÀI KHOẢN</th>
                <th scope="col">TIỀN TỆ</th>
                <th scope="col">SỐ DƯ ĐÃ GHI SỔ</th>
                <th scope="col">TRẠNG THÁI</th>
              </tr>
            </thead>
            <tbody>
              {accounts.map((account) => (
                <tr key={account.accountId}>
                  <td><code>{account.maskedAccountNumber}</code></td>
                  <td>{account.accountType}</td>
                  <td>{account.currency}</td>
                  <td>
                    <AccountBalanceCell
                      key={`${account.accountId}:${account.currency}`}
                      accountId={account.accountId}
                      currency={account.currency}
                      signInAgainAction={signInAgainAction}
                    />
                  </td>
                  <td>
                    <span className={`directory-status ${account.status === "ACTIVE" ? "is-active" : "is-disabled"}`}>
                      {statusLabel(account.status)} ({account.status})
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <p className="directory-disclaimer">
        Account Service xác định quyền truy cập theo Party của Identity. Số dư hiển thị là số dư
        đã ghi sổ từ Ledger, không phải số dư khả dụng; lịch sử và thao tác tài khoản chưa hiển thị.
      </p>
    </section>
  );
}
