"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";

type Beneficiary = {
  beneficiaryId: string;
  nickname: string;
  beneficiaryType: "INTERNAL" | "INTERBANK";
  destinationReference: string;
  bankCode: string | null;
  createdAt: string;
};

export function BeneficiariesWorkspace() {
  const [items, setItems] = useState<Beneficiary[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshKey, setRefreshKey] = useState(0);

  const [nickname, setNickname] = useState("");
  const [beneficiaryType, setBeneficiaryType] = useState<"INTERNAL" | "INTERBANK">("INTERNAL");
  const [destinationReference, setDestinationReference] = useState("");
  const [bankCode, setBankCode] = useState("");

  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [editingId, setEditingId] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    void fetch("/api/beneficiaries", { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (!active) return;
        if (!response.ok) {
          setError("Không thể tải danh bạ người thụ hưởng.");
          setLoading(false);
          return;
        }
        const data = (await response.json()) as { items?: Beneficiary[] };
        if (!active) return;
        setItems(Array.isArray(data.items) ? data.items : []);
        setLoading(false);
      })
      .catch(() => {
        if (active) {
          setError("Tạm thời không kết nối được Transfer Service (503).");
          setLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, [refreshKey]);

  function startEdit(item: Beneficiary) {
    setEditingId(item.beneficiaryId);
    setNickname(item.nickname);
    setBeneficiaryType(item.beneficiaryType);
    setDestinationReference(item.destinationReference);
    setBankCode(item.bankCode ?? "");
    setError(null);
    setNotice(null);
  }

  async function handleAdd(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const target = editingId ? `/api/beneficiaries/${editingId}` : "/api/beneficiaries";
      const response = await fetch(target, {
        method: editingId ? "PATCH" : "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "same-origin",
        cache: "no-store",
        body: JSON.stringify({
          nickname: nickname.trim(),
          beneficiaryType,
          destinationReference: destinationReference.trim(),
          ...(beneficiaryType === "INTERBANK" ? { bankCode: bankCode.trim().toUpperCase() } : {}),
        }),
      });
      if (!response.ok) {
        setError(
          response.status === 400
            ? "Dữ liệu chưa hợp lệ. Thụ hưởng INTERNAL cần Account UUID; INTERBANK cần mã ngân hàng."
            : "Không thể lưu người thụ hưởng.",
        );
        return;
      }
      setEditingId(null);
      setNickname("");
      setDestinationReference("");
      setBankCode("");
      setNotice(editingId ? "Đã cập nhật người thụ hưởng." : "Đã lưu người thụ hưởng vào danh bạ.");
      setLoading(true);
      setRefreshKey((value) => value + 1);
    } finally {
      setBusy(false);
    }
  }

  async function handleDelete(beneficiaryId: string) {
    if (!window.confirm("Xác nhận xóa người thụ hưởng này?")) return;
    setError(null);
    setNotice(null);
    setBusy(true);
    try {
      const response = await fetch(`/api/beneficiaries/${beneficiaryId}`, {
        method: "DELETE",
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setError("Không thể xóa người thụ hưởng.");
        return;
      }
      setItems((current) => current.filter((item) => item.beneficiaryId !== beneficiaryId));
      setNotice("Đã xóa người thụ hưởng.");
    } finally {
      setBusy(false);
    }
  }

  async function copyRef(item: Beneficiary) {
    try {
      await navigator.clipboard.writeText(item.destinationReference);
      setCopiedId(item.beneficiaryId);
      setTimeout(() => setCopiedId((cur) => (cur === item.beneficiaryId ? null : cur)), 2000);
    } catch {
      // Clipboard may be unavailable.
    }
  }

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="beneficiary-add-title">
        <div className="panel-heading">
          <h2 id="beneficiary-add-title">Thêm người thụ hưởng</h2>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
            <Link className="bank-button secondary" href="/transfers/internal">Chuyển nội bộ</Link>
            <Link className="bank-button secondary" href="/corporate">Chuyển liên ngân hàng</Link>
          </div>
        </div>
        <form className="bank-form" onSubmit={(event) => void handleAdd(event)} noValidate>
          <div className="form-grid">
            <label>
              Tên gợi nhớ <span aria-hidden="true">*</span>
              <input
                maxLength={120}
                placeholder="vd: Tài khoản tiết kiệm / Công ty ABC"
                value={nickname}
                onChange={(event) => setNickname(event.target.value)}
                required
              />
            </label>
            <label>
              Loại chuyển khoản
              <select
                value={beneficiaryType}
                onChange={(event) => setBeneficiaryType(event.target.value as "INTERNAL" | "INTERBANK")}
              >
                <option value="INTERNAL">Nội bộ (INTERNAL)</option>
                <option value="INTERBANK">Liên ngân hàng (INTERBANK)</option>
              </select>
            </label>
            <label className={beneficiaryType === "INTERBANK" ? undefined : "full-row"}>
              {beneficiaryType === "INTERNAL" ? "Account UUID đích" : "Số tài khoản / tham chiếu đích"}{" "}
              <span aria-hidden="true">*</span>
              <input
                maxLength={255}
                placeholder={beneficiaryType === "INTERNAL" ? "UUID tài khoản đích" : "vd: 0123456789"}
                value={destinationReference}
                onChange={(event) => setDestinationReference(event.target.value)}
                required
              />
            </label>
            {beneficiaryType === "INTERBANK" ? (
              <label>
                Mã ngân hàng <span aria-hidden="true">*</span>
                <input
                  maxLength={32}
                  placeholder="vd: VCB, TCB, BIDV"
                  value={bankCode}
                  onChange={(event) => setBankCode(event.target.value.toUpperCase())}
                  required
                />
              </label>
            ) : null}
          </div>
          <div className="form-actions">
            <button className="bank-button" disabled={busy} type="submit">
              {editingId ? "Cập nhật người thụ hưởng" : "Lưu người thụ hưởng"}
            </button>
            {editingId ? (
              <button
                className="bank-button secondary"
                type="button"
                onClick={() => {
                  setEditingId(null);
                  setNickname("");
                  setDestinationReference("");
                  setBankCode("");
                }}
              >
                Hủy sửa
              </button>
            ) : null}
          </div>
        </form>
      </section>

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

      <section className="bank-panel" aria-labelledby="beneficiary-list-title">
        <div className="panel-heading">
          <h2 id="beneficiary-list-title">Danh bạ đã lưu</h2>
          <StatusBadge tone="success">{`${items.length} MỤC`}</StatusBadge>
        </div>
        {loading ? (
          <div className="state-box" role="status">Đang tải danh bạ…</div>
        ) : items.length === 0 ? (
          <div className="state-box">Chưa có người thụ hưởng nào được lưu.</div>
        ) : (
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Tên gợi nhớ</th>
                  <th>Loại</th>
                  <th>Ngân hàng</th>
                  <th>Tham chiếu / Account UUID</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {items.map((item) => (
                  <tr key={item.beneficiaryId}>
                    <td><strong>{item.nickname}</strong></td>
                    <td><StatusBadge tone={item.beneficiaryType === "INTERNAL" ? "success" : "warning"}>{item.beneficiaryType}</StatusBadge></td>
                    <td>{item.bankCode ?? "Nội bộ"}</td>
                    <td>
                      <code>{item.destinationReference}</code>{" "}
                      <button className="link-button" onClick={() => void copyRef(item)} type="button">
                        {copiedId === item.beneficiaryId ? "Đã chép" : "Chép"}
                      </button>
                    </td>
                    <td>
                      <button
                        className="link-button"
                        disabled={busy}
                        onClick={() => startEdit(item)}
                        type="button"
                      >
                        Sửa
                      </button>{" · "}
                      <button
                        className="link-button"
                        disabled={busy}
                        onClick={() => void handleDelete(item.beneficiaryId)}
                        type="button"
                      >
                        Xóa
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
