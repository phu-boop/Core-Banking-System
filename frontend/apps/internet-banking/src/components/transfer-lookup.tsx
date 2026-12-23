"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { parseRetailTransfer, type RetailTransfer } from "@corebank/api-contracts";

export function TransferLookup({ transferId }: { transferId: string }) {
  const [state, setState] = useState<"loading" | "ready" | "unauthorized" | "forbidden" | "error">("loading");
  const [transfer, setTransfer] = useState<RetailTransfer | null>(null);
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let active = true;
    void fetch(`/api/transfers/internal/${encodeURIComponent(transferId)}`, {
      headers: { Accept: "application/json" },
      cache: "no-store",
      credentials: "same-origin",
    }).then(async (response) => {
      if (response.status === 401) return { status: "unauthorized" } as const;
      if (response.status === 403) return { status: "forbidden" } as const;
      if (!response.ok) return { status: "error" } as const;
      const payload: unknown = await response.json();
      const parsed = parseRetailTransfer(payload);
      return parsed ? { status: "ready", transfer: parsed } as const : { status: "error" } as const;
    }).catch((error: unknown) => {
      if (error instanceof TypeError) return { status: "error" } as const;
      throw error;
    }).then((result) => {
      if (active) {
        setState(result.status);
        if (result.status === "ready") setTransfer(result.transfer);
      }
    });
    return () => { active = false; };
  }, [transferId, attempt]);

  if (state === "loading") return <section className="bank-panel state-box" role="status">Đang tải trạng thái…</section>;
  if (state === "unauthorized") {
    return <section className="bank-panel state-box error" role="alert"><strong>Phiên đăng nhập đã hết hạn</strong><p>Đăng nhập lại để xem trạng thái chuyển tiền.</p><Link className="bank-button secondary" href="/login">Đăng nhập lại</Link></section>;
  }
  if (state === "forbidden") {
    return <section className="bank-panel state-box error" role="alert"><strong>Không đủ quyền xem giao dịch</strong><p>Quyền truy cập giao dịch được xác minh bởi Transfer Service.</p><Link className="bank-button secondary" href="/forbidden">Thông tin quyền truy cập</Link></section>;
  }
  if (state === "error" || !transfer) {
    return (
      <section className="bank-panel state-box error" role="alert">
        <strong>Không thể tải trạng thái</strong>
        <p>Giao dịch không tồn tại trong phạm vi của bạn hoặc dịch vụ chưa khả dụng.</p>
        <button className="bank-button secondary" type="button" onClick={() => { setState("loading"); setAttempt((value) => value + 1); }}>Thử lại</button>
      </section>
    );
  }
  return (
    <section className="bank-panel state-box">
      <strong>Trạng thái: {transfer.status}</strong>
      <p>Mã giao dịch: <code>{transfer.transactionId}</code></p>
      <p>Mã chuyển tiền: <code>{transfer.transferId}</code></p>
      {transfer.ledgerJournalId ? <p>Ledger journal: <code>{transfer.ledgerJournalId}</code></p> : null}
    </section>
  );
}
