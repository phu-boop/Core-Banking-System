"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { parseRetailTransfer, type RetailTransfer } from "@corebank/api-contracts";
import { parseProblem, toastForError } from "@/lib/api-error";
import { StatusBadge } from "@corebank/ui/status-badge";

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
      if (response.status === 401) return { status: "unauthorized", payload: null } as const;
      if (response.status === 403) return { status: "forbidden", payload: null } as const;
      if (!response.ok) {
        const payload: unknown = await response.json().catch(() => null);
        return { status: "error", payload } as const;
      }
      const payload: unknown = await response.json();
      const parsed = parseRetailTransfer(payload);
      return parsed ? { status: "ready", transfer: parsed, payload: null } as const : { status: "error", payload } as const;
    }).catch((error: unknown) => {
      if (error instanceof TypeError) return { status: "error", payload: null } as const;
      throw error;
    }).then((result) => {
      if (active) {
        if (result.status !== "ready") {
          toastForError(result.status, parseProblem(result.payload), {});
        }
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
    <section className="bank-panel" id="printable-transfer-receipt">
      <style>{`
        @media print {
          aside, header, .no-print { display: none !important; }
          #printable-transfer-receipt { border: 1px solid #000; box-shadow: none; }
        }
      `}</style>
      <div className="panel-heading">
        <div>
          <p className="eyebrow">BIÊN LAI CHUYỂN TIỀN NỘI BỘ</p>
          <h2>Core Banking System</h2>
        </div>
        <StatusBadge tone={transfer.status === "SETTLED" ? "success" : transfer.status === "FAILED" ? "danger" : "warning"}>
          {transfer.status}
        </StatusBadge>
      </div>
      <dl className="review-grid" style={{ padding: "0 22px 18px" }}>
        <div><dt>Mã chuyển tiền (Transfer ID)</dt><dd><code>{transfer.transferId}</code></dd></div>
        <div><dt>Mã giao dịch (Transaction ID)</dt><dd><code>{transfer.transactionId}</code></dd></div>
        <div><dt>Ledger Journal ID</dt><dd><code>{transfer.ledgerJournalId ?? "Chưa ghi sổ"}</code></dd></div>
        <div><dt>Thời điểm in</dt><dd>{new Date().toLocaleString("vi-VN")}</dd></div>
      </dl>
      <div className="form-actions no-print" style={{ padding: "0 22px 20px", flexWrap: "wrap" }}>
        <button className="bank-button" type="button" onClick={() => window.print()}>
          In biên lai
        </button>
        <Link className="bank-button secondary" href="/transactions">
          Về lịch sử giao dịch
        </Link>
      </div>
    </section>
  );
}
