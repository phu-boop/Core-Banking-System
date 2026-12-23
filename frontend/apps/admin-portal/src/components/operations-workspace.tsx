"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import type { FormEvent } from "react";
import { isUuid } from "@corebank/api-contracts/user-provisioning";
import { ProvisioningRequestListPanel } from "./provisioning-request-list-panel";

export function OperationsWorkspace() {
  const router = useRouter();
  const [requestId, setRequestId] = useState("");
  const [error, setError] = useState<string | null>(null);

  function openRequest(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = requestId.trim();
    if (!isUuid(trimmed)) {
      setError("Mã yêu cầu phải là UUID hợp lệ.");
      return;
    }
    setError(null);
    router.push(`/user-provisioning/${trimmed}`);
  }

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="ops-lookup-title">
        <div className="panel-heading">
          <h2 id="ops-lookup-title">Mở yêu cầu theo mã</h2>
        </div>
        <form className="bank-form" onSubmit={openRequest} noValidate>
          <p className="muted-note">
            Operator có thể mở chi tiết bằng request ID ngay cả khi chưa có grant đọc danh sách chi nhánh. Quyền
            operator, trạng thái yêu cầu và separation of duties vẫn do backend kiểm tra.
          </p>
          <label>
            Request ID (UUID)
            <input
              autoComplete="off"
              maxLength={36}
              onChange={(event) => setRequestId(event.target.value)}
              value={requestId}
            />
          </label>
          {error ? <p className="field-error" role="alert">{error}</p> : null}
          <div className="form-actions">
            <button className="bank-button" type="submit">Mở yêu cầu</button>
          </div>
        </form>
      </section>
      <ProvisioningRequestListPanel
        description="Chọn yêu cầu APPROVED/PARTIAL để apply hoặc READY_TO_ACTIVATE để activate."
        emptyMessage="Chưa có yêu cầu nào trong phạm vi chi nhánh."
        title="Danh sách yêu cầu cho vận hành"
      />
    </div>
  );
}
