"use client";

import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";
import { isCashUuid } from "@corebank/api-contracts/teller-cash";

type DrawerInfo = {
  drawerId: string;
  branchId: string;
  glAccountId: string;
  currency: string;
  status: string;
};

type DrawerDailySummary = {
  depositTotal: number | string;
  withdrawalTotal: number | string;
  postedCount: number;
  pendingApprovalCount: number;
  unknownCount: number;
};

type DrawerSnapshot = {
  drawer: DrawerInfo | null;
  dailySummary: DrawerDailySummary;
};

function formatMoney(value: number | string): string {
  const num = Number(value);
  if (!Number.isFinite(num)) return String(value);
  return `${num.toLocaleString("vi-VN")} VND`;
}

export function CashDrawerWorkspace() {
  const [snapshot, setSnapshot] = useState<DrawerSnapshot | null>(null);
  const [glAccountId, setGlAccountId] = useState("");
  const [refreshKey, setRefreshKey] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    void fetch("/api/cash/drawer", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active) return;
        if (!response.ok) {
          setError(
            response.status === 403
              ? "Tài khoản chưa có quyền cash:read trên chi nhánh này (403)."
              : "Không tải được trạng thái quỹ tiền mặt.",
          );
          return;
        }
        const data = (await response.json()) as DrawerSnapshot;
        if (!active) return;
        setSnapshot(data);
        if (data.drawer?.glAccountId) setGlAccountId(data.drawer.glAccountId);
        setError(null);
      })
      .catch(() => {
        if (active) setError("Tạm thời không kết nối được Cash Service (503).");
      });
    return () => {
      active = false;
    };
  }, [refreshKey]);

  async function handleOpen(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setNotice(null);
    if (!isCashUuid(glAccountId.trim())) {
      setError("GL Account ID phải là UUID hợp lệ.");
      return;
    }
    setBusy(true);
    try {
      const response = await fetch("/api/cash/drawer/open", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify({ glAccountId: glAccountId.trim() }),
      });
      if (!response.ok) {
        setError(
          response.status === 403
            ? "Mở quỹ quầy yêu cầu quyền cash:approve trên chi nhánh này (403)."
            : "Không thể mở quỹ tiền mặt.",
        );
        return;
      }
      setNotice("Đã mở quỹ tiền mặt chi nhánh.");
      setRefreshKey((value) => value + 1);
    } finally {
      setBusy(false);
    }
  }

  async function handleClose() {
    if (!window.confirm("Xác nhận đóng quỹ tiền mặt chi nhánh?")) return;
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const response = await fetch("/api/cash/drawer/close", {
        method: "POST",
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setError(
          response.status === 403
            ? "Đóng quỹ quầy yêu cầu quyền cash:approve trên chi nhánh này (403)."
            : "Không thể đóng quỹ tiền mặt.",
        );
        return;
      }
      setNotice("Đã đóng quỹ tiền mặt chi nhánh.");
      setRefreshKey((value) => value + 1);
    } finally {
      setBusy(false);
    }
  }

  const net = snapshot
    ? Number(snapshot.dailySummary.depositTotal) - Number(snapshot.dailySummary.withdrawalTotal)
    : 0;

  return (
    <div className="provisioning-stack">
      {error ? (
        <section className="bank-panel" role="alert">
          <div className="state-box"><p className="field-error" style={{ margin: 0 }}>{error}</p></div>
        </section>
      ) : null}
      {notice ? (
        <section className="bank-panel" role="status">
          <div className="state-box"><strong>{notice}</strong></div>
        </section>
      ) : null}

      <section className="bank-panel" aria-labelledby="cash-drawer-status-title">
        <div className="panel-heading">
          <h2 id="cash-drawer-status-title">Trạng thái quỹ quầy</h2>
          <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
            {snapshot?.drawer ? (
              <StatusBadge tone={snapshot.drawer.status === "OPEN" ? "success" : "danger"}>
                {snapshot.drawer.status}
              </StatusBadge>
            ) : (
              <StatusBadge tone="neutral">CHƯA KHỞI TẠO</StatusBadge>
            )}
            <button
              className="bank-button secondary"
              disabled={busy}
              onClick={() => setRefreshKey((value) => value + 1)}
              type="button"
            >
              Tải lại
            </button>
          </div>
        </div>

        {snapshot ? (
          <div className="form-grid" style={{ padding: "0 22px 18px" }}>
            <div className="state-box">
              <p className="muted-note">Tổng nộp hôm nay (POSTED)</p>
              <strong style={{ fontSize: 20 }}>{formatMoney(snapshot.dailySummary.depositTotal)}</strong>
            </div>
            <div className="state-box">
              <p className="muted-note">Tổng rút hôm nay (POSTED)</p>
              <strong style={{ fontSize: 20 }}>{formatMoney(snapshot.dailySummary.withdrawalTotal)}</strong>
            </div>
            <div className="state-box">
              <p className="muted-note">Chênh lệch ròng (Nộp − Rút)</p>
              <strong style={{ fontSize: 20 }}>{formatMoney(net)}</strong>
            </div>
            <div className="state-box">
              <p className="muted-note">Giao dịch hôm nay / Chờ duyệt / Chưa rõ</p>
              <strong style={{ fontSize: 20 }}>
                {snapshot.dailySummary.postedCount} / {snapshot.dailySummary.pendingApprovalCount} /{" "}
                {snapshot.dailySummary.unknownCount}
              </strong>
            </div>
          </div>
        ) : (
          <div className="state-box" role="status">Đang tải thông tin quỹ tiền mặt…</div>
        )}

        {snapshot?.drawer ? (
          <div className="form-grid" style={{ padding: "0 22px 18px" }}>
            <div>
              <p className="muted-note">Drawer ID</p>
              <code>{snapshot.drawer.drawerId}</code>
            </div>
            <div>
              <p className="muted-note">Branch ID</p>
              <code>{snapshot.drawer.branchId}</code>
            </div>
            <div>
              <p className="muted-note">GL Account ID</p>
              <code>{snapshot.drawer.glAccountId}</code>
            </div>
            <div>
              <p className="muted-note">Tiền tệ</p>
              <strong>{snapshot.drawer.currency}</strong>
            </div>
          </div>
        ) : null}
      </section>

      <section className="bank-panel" aria-labelledby="cash-drawer-actions-title">
        <div className="panel-heading">
          <h2 id="cash-drawer-actions-title">Mở / Đóng quỹ tiền mặt (EOD)</h2>
          <StatusBadge tone="warning">cash:approve</StatusBadge>
        </div>
        <form className="bank-form" onSubmit={(event) => void handleOpen(event)} noValidate>
          <div className="form-grid">
            <label className="full-row">
              GL Account ID (Tài khoản tiền mặt chi nhánh, UUID) <span aria-hidden="true">*</span>
              <input
                maxLength={36}
                placeholder="UUID tài khoản GL tiền mặt trong Ledger"
                value={glAccountId}
                onChange={(event) => setGlAccountId(event.target.value)}
                required
              />
            </label>
          </div>
          <div className="form-actions">
            <button className="bank-button" disabled={busy} type="submit">
              Mở quỹ (OPEN)
            </button>
            <button
              className="bank-button secondary"
              disabled={busy || !snapshot?.drawer || snapshot.drawer.status !== "OPEN"}
              onClick={() => void handleClose()}
              type="button"
            >
              Đóng quỹ cuối ngày (CLOSED)
            </button>
          </div>
        </form>
      </section>
    </div>
  );
}
