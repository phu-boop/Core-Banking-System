"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { formatVnd, parseAccounts, parsePostedBalance, type AccountSummary } from "@corebank/api-contracts";
import { StatusBadge } from "@corebank/ui/status-badge";

type LoadState =
  | { status: "loading" }
  | { status: "ready"; accounts: AccountSummary[] }
  | { status: "unauthorized" | "forbidden" | "unavailable" | "invalid-response" };

function message(status: Exclude<LoadState["status"], "loading" | "ready">): string {
  switch (status) {
    case "unauthorized": return "Phiên đăng nhập đã hết hạn. Đăng nhập lại để tiếp tục.";
    case "forbidden": return "Hồ sơ chưa được cấp quyền xem tài khoản.";
    case "unavailable": return "Account Service chưa khả dụng. Hãy thử tải lại.";
    case "invalid-response": return "Không thể xác nhận dữ liệu tài khoản từ dịch vụ.";
  }
}

function useAccounts() {
  const [state, setState] = useState<LoadState>({ status: "loading" });
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let active = true;
    void fetch("/api/accounts", {
      headers: { Accept: "application/json" },
      credentials: "same-origin",
      cache: "no-store",
    }).then(async (response) => {
      if (response.status === 401) return { status: "unauthorized" } as const;
      if (response.status === 403) return { status: "forbidden" } as const;
      if (!response.ok) return { status: "unavailable" } as const;
      const payload: unknown = await response.json();
      const accounts = parseAccounts(payload);
      return accounts ? { status: "ready", accounts } as const : { status: "invalid-response" } as const;
    }).catch((error: unknown) => {
      if (error instanceof TypeError) return { status: "unavailable" } as const;
      throw error;
    }).then((nextState) => {
      if (active) setState(nextState);
    });
    return () => {
      active = false;
    };
  }, [attempt]);
  return { state, retry: () => { setState({ status: "loading" }); setAttempt((value) => value + 1); } };
}

function PostedBalance({ account }: { account: AccountSummary }) {
  const [state, setState] = useState<"loading" | "loaded" | "unauthorized" | "unavailable" | "forbidden" | "not-found">("loading");
  const [balance, setBalance] = useState<{ postedBalance: string; currency: string; asOf: string } | null>(null);
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let active = true;
    void fetch(`/api/accounts/${account.accountId}/balance`, {
      headers: { Accept: "application/json" },
      credentials: "same-origin",
      cache: "no-store",
    }).then(async (response) => {
      if (response.status === 401) return { status: "unauthorized" } as const;
      if (response.status === 403) return { status: "forbidden" } as const;
      if (response.status === 404) return { status: "not-found" } as const;
      if (!response.ok) return { status: "unavailable" } as const;
      const payload: unknown = await response.json();
      const parsed = parsePostedBalance(payload, account.accountId, account.currency);
      return parsed ? { status: "loaded", balance: parsed } as const : { status: "unavailable" } as const;
    }).catch((error: unknown) => {
      if (error instanceof TypeError) return { status: "unavailable" } as const;
      throw error;
    }).then((result) => {
      if (active) {
        setState(result.status);
        if (result.status === "loaded") setBalance(result.balance);
      }
    });
    return () => {
      active = false;
    };
  }, [account.accountId, account.currency, attempt]);

  if (state === "loaded" && balance) {
    return (
      <div className="balance-value" aria-live="polite">
        <strong>{balance.currency === "VND" ? formatVnd(balance.postedBalance) : `${balance.postedBalance} ${balance.currency}`}</strong>
        <time dateTime={balance.asOf}>
          Số dư đã ghi sổ · {new Intl.DateTimeFormat("vi-VN", { dateStyle: "medium", timeStyle: "short" }).format(new Date(balance.asOf))}
        </time>
      </div>
    );
  }
  if (state === "unauthorized") {
    return <Link className="link-button" href="/login">Phiên hết hạn · đăng nhập lại</Link>;
  }
  if (state === "forbidden") {
    return <Link className="link-button" href="/forbidden">Không có quyền xem tài khoản</Link>;
  }
  if (state === "loading") return <span role="status">Đang tải số dư…</span>;
  const label = state === "not-found" ? "Không tìm thấy tài khoản"
      : "Chưa tải được số dư Ledger";
  return (
    <div>
      <span role="status">{label}</span>
      {state === "unavailable" ? (
        <button className="link-button" type="button" onClick={() => { setState("loading"); setAttempt((value) => value + 1); }}>
          Thử lại
        </button>
      ) : null}
    </div>
  );
}

export function AccountDirectory({ limit }: { limit?: number }) {
  const { state, retry } = useAccounts();
  return (
    <section className="bank-panel dashboard-account-panel" aria-labelledby="accounts-heading">
      <div className="panel-heading">
        <div>
          <p className="eyebrow">ACCOUNT SERVICE · LEDGER</p>
          <h2 id="accounts-heading">Tài khoản của bạn</h2>
        </div>
        <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
          {state.status === "ready" ? <span>{state.accounts.length} tài khoản</span> : null}
          <Link className="bank-button secondary" href="/accounts/open">+ Mở tài khoản</Link>
        </div>
      </div>
      {state.status === "loading" ? (
        <div className="state-box" role="status">Đang tải tài khoản…</div>
      ) : state.status !== "ready" ? (
        <div className="state-box error" role="alert">
          <strong>Không thể tải tài khoản</strong>
          <p>{message(state.status)}</p>
          {state.status === "unauthorized" ? <Link className="bank-button secondary" href="/login">Đăng nhập lại</Link> : null}
          {state.status === "forbidden" ? <Link className="bank-button secondary" href="/forbidden">Thông tin quyền truy cập</Link> : null}
          {state.status !== "unauthorized" && state.status !== "forbidden" ? (
            <button className="bank-button secondary" type="button" onClick={retry}>Tải lại</button>
          ) : null}
        </div>
      ) : state.accounts.length === 0 ? (
        <div className="state-box">
          <strong>Bạn chưa có tài khoản</strong>
          <p>Tài khoản sẽ hiển thị sau khi được liên kết với hồ sơ của bạn.</p>
        </div>
      ) : (
        <>
          <div className="data-table-scroll">
            <table className="data-table account-list-table">
              <thead>
                <tr>
                  <th scope="col">TÀI KHOẢN</th>
                  <th scope="col">LOẠI</th>
                  <th scope="col">SỐ DƯ ĐÃ GHI SỔ</th>
                  <th scope="col">TRẠNG THÁI</th>
                </tr>
              </thead>
              <tbody>
                {state.accounts.slice(0, limit).map((account) => (
                  <tr key={account.accountId}>
                    <td>
                      <Link className="link-button" href={`/accounts/${account.accountId}`}>
                        <code>{account.maskedAccountNumber}</code>
                      </Link>
                    </td>
                    <td>{account.accountType} · {account.currency}</td>
                    <td><PostedBalance account={account} /></td>
                    <td>
                      <StatusBadge tone={account.status === "ACTIVE" ? "success" : "warning"}>
                        {account.status === "ACTIVE" ? "Đang hoạt động" : account.status === "BLOCKED" ? "Đã khóa" : "Đã đóng"}
                      </StatusBadge>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {limit && state.accounts.length > limit ? (
            <div className="panel-heading">
              <span>Hiển thị {limit} trong {state.accounts.length} tài khoản</span>
              <Link className="bank-button secondary" href="/accounts">Xem tất cả</Link>
            </div>
          ) : null}
          <p className="muted-note" style={{ padding: "0 20px 16px" }}>
            Đây là số dư đã ghi sổ từ Ledger, không phải số dư khả dụng. Bấm vào số tài khoản để xem chi tiết và lịch sử giao dịch.
          </p>
        </>
      )}
    </section>
  );
}
