"use client";

import { useState, type FormEvent } from "react";
import {
  auditErrorMessage,
  auditResultTone,
  buildAuditSearchQuery,
  parseAuditRecordList,
  requestAuditBff,
  type AuditRecord,
} from "@corebank/api-contracts/audit";
import { StatusBadge } from "@corebank/ui/status-badge";

function formatTimestamp(value: string) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString("vi-VN");
}

export function AuditSearchWorkspace() {
  const [actorId, setActorId] = useState("");
  const [resourceType, setResourceType] = useState("");
  const [resourceId, setResourceId] = useState("");
  const [organizationId, setOrganizationId] = useState("");
  const [branchId, setBranchId] = useState("");
  const [limit, setLimit] = useState("100");
  const [records, setRecords] = useState<AuditRecord[]>([]);
  const [selected, setSelected] = useState<AuditRecord | null>(null);
  const [hasSearched, setHasSearched] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function handleSearch(event: FormEvent) {
    event.preventDefault();
    setLoading(true);
    setError(null);
    setSelected(null);

    const parsedLimit = Number.parseInt(limit, 10);
    const query = buildAuditSearchQuery({
      ...(actorId.trim() ? { actorId: actorId.trim() } : {}),
      ...(resourceType.trim() ? { resourceType: resourceType.trim() } : {}),
      ...(resourceId.trim() ? { resourceId: resourceId.trim() } : {}),
      ...(organizationId.trim() ? { organizationId: organizationId.trim() } : {}),
      ...(branchId.trim() ? { branchId: branchId.trim() } : {}),
      limit: Number.isFinite(parsedLimit) ? parsedLimit : 100,
    });

    const result = await requestAuditBff(`/api/audit/records?${query}`);
    setLoading(false);
    setHasSearched(true);

    if (!result.ok) {
      setRecords([]);
      setError(auditErrorMessage(result.error, result.problem?.detail));
      return;
    }

    const parsed = parseAuditRecordList(result.payload);
    if (!parsed) {
      setRecords([]);
      setError(auditErrorMessage("invalid_response"));
      return;
    }
    setRecords(parsed);
  }

  function handleReset() {
    setActorId("");
    setResourceType("");
    setResourceId("");
    setOrganizationId("");
    setBranchId("");
    setLimit("100");
    setError(null);
    setSelected(null);
    setRecords([]);
    setHasSearched(false);
  }

  return (
    <div style={{ display: "grid", gap: "1.25rem" }}>
      <section className="panel" aria-labelledby="audit-filter-heading">
        <div className="panel-header">
          <div>
            <h2 id="audit-filter-heading">Bộ lọc sự kiện kiểm toán</h2>
            <p className="muted">
              Chỉ đọc (immutable). Không hiển thị secret hoặc PII nhạy cảm; giới hạn tối đa 200 bản ghi/lần.
            </p>
          </div>
        </div>
        <form onSubmit={handleSearch} className="bank-form">
          <div className="form-grid" style={{ display: "grid", gap: "0.9rem", gridTemplateColumns: "repeat(auto-fit, minmax(210px, 1fr))" }}>
            <label className="form-field">
              <span>Actor ID</span>
              <input
                className="bank-input"
                value={actorId}
                onChange={(e) => setActorId(e.target.value)}
                maxLength={255}
                placeholder="vd: sub hoặc actor-id"
              />
            </label>
            <label className="form-field">
              <span>Resource Type</span>
              <input
                className="bank-input"
                value={resourceType}
                onChange={(e) => setResourceType(e.target.value)}
                maxLength={255}
                placeholder="vd: Transfer, Account, Branch"
              />
            </label>
            <label className="form-field">
              <span>Resource ID</span>
              <input
                className="bank-input"
                value={resourceId}
                onChange={(e) => setResourceId(e.target.value)}
                maxLength={255}
                placeholder="UUID hoặc mã tài nguyên"
              />
            </label>
            <label className="form-field">
              <span>Organization ID</span>
              <input
                className="bank-input"
                value={organizationId}
                onChange={(e) => setOrganizationId(e.target.value)}
                maxLength={255}
                placeholder="ID tổ chức (nếu có)"
              />
            </label>
            <label className="form-field">
              <span>Branch ID</span>
              <input
                className="bank-input"
                value={branchId}
                onChange={(e) => setBranchId(e.target.value)}
                maxLength={255}
                placeholder="ID chi nhánh (nếu có)"
              />
            </label>
            <label className="form-field">
              <span>Giới hạn (1–200)</span>
              <input
                className="bank-input"
                type="number"
                min={1}
                max={200}
                value={limit}
                onChange={(e) => setLimit(e.target.value)}
              />
            </label>
          </div>
          <div style={{ display: "flex", gap: "0.75rem", marginTop: "1rem", flexWrap: "wrap" }}>
            <button className="bank-button" type="submit" disabled={loading}>
              {loading ? "Đang tra cứu..." : "Tra cứu audit"}
            </button>
            <button className="bank-button secondary" type="button" onClick={handleReset} disabled={loading}>
              Xóa bộ lọc
            </button>
          </div>
        </form>
      </section>

      {error ? (
        <section className="panel" role="alert">
          <p className="field-error" style={{ margin: 0 }}>{error}</p>
        </section>
      ) : null}

      <section className="panel" aria-labelledby="audit-results-heading">
        <div className="panel-header">
          <div>
            <h2 id="audit-results-heading">Kết quả tra cứu</h2>
            <p className="muted">
              {hasSearched ? `Hiển thị ${records.length} bản ghi (sắp xếp mới nhất trước).` : "Nhập bộ lọc hoặc bấm Tra cứu audit để tải dữ liệu."}
            </p>
          </div>
        </div>
        {!hasSearched ? (
          <div style={{ padding: "1.25rem 0" }}>
            <p style={{ fontWeight: 600, margin: "0 0 0.25rem" }}>Chưa thực hiện tra cứu</p>
            <p className="muted" style={{ margin: 0 }}>
              Mọi lượt tra cứu audit đều yêu cầu quyền <code>audit:read</code> và được ghi nhận truy vết.
            </p>
          </div>
        ) : records.length === 0 && !error ? (
          <div style={{ padding: "1.25rem 0" }}>
            <p style={{ fontWeight: 600, margin: "0 0 0.25rem" }}>Không tìm thấy bản ghi phù hợp</p>
            <p className="muted" style={{ margin: 0 }}>
              Thử nới lỏng tiêu chí lọc actor, resource, tổ chức hoặc chi nhánh.
            </p>
          </div>
        ) : (
          <div className="table-wrap" style={{ overflowX: "auto" }}>
            <table className="bank-table" style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead>
                <tr>
                  <th>Thời điểm</th>
                  <th>Action</th>
                  <th>Kết quả</th>
                  <th>Actor</th>
                  <th>Kênh</th>
                  <th>Resource</th>
                  <th>Correlation ID</th>
                  <th>Chi tiết</th>
                </tr>
              </thead>
              <tbody>
                {records.map((record) => (
                  <tr key={record.auditRecordId}>
                    <td style={{ whiteSpace: "nowrap" }}>{formatTimestamp(record.occurredAt)}</td>
                    <td><code>{record.action}</code></td>
                    <td>
                      <StatusBadge tone={auditResultTone(record.result)}>
                        {record.result}
                      </StatusBadge>
                    </td>
                    <td><code>{record.actorId}</code></td>
                    <td>{record.channel}</td>
                    <td>
                      <span>{record.resourceType}</span>
                      <div className="muted"><code>{record.resourceId}</code></div>
                    </td>
                    <td><code>{record.correlationId}</code></td>
                    <td>
                      <button
                        type="button"
                        className="bank-button secondary"
                        onClick={() => setSelected(record)}
                      >
                        Xem
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {selected ? (
        <section className="panel" aria-labelledby="audit-detail-heading">
          <div className="panel-header" style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
            <h2 id="audit-detail-heading">Chi tiết bản ghi bất biến</h2>
            <button type="button" className="bank-button secondary" onClick={() => setSelected(null)}>
              Đóng
            </button>
          </div>
          <dl style={{ display: "grid", gap: "0.65rem", gridTemplateColumns: "minmax(160px, 220px) 1fr", margin: 0 }}>
            <dt className="muted">Audit Record ID</dt><dd><code>{selected.auditRecordId}</code></dd>
            <dt className="muted">Event ID</dt><dd><code>{selected.eventId}</code></dd>
            <dt className="muted">Actor ID</dt><dd><code>{selected.actorId}</code></dd>
            <dt className="muted">Kênh</dt><dd>{selected.channel}</dd>
            <dt className="muted">Action</dt><dd><code>{selected.action}</code></dd>
            <dt className="muted">Kết quả</dt><dd><StatusBadge tone={auditResultTone(selected.result)}>{selected.result}</StatusBadge></dd>
            <dt className="muted">Resource Type</dt><dd>{selected.resourceType}</dd>
            <dt className="muted">Resource ID</dt><dd><code>{selected.resourceId}</code></dd>
            <dt className="muted">Organization ID</dt><dd>{selected.organizationId ? <code>{selected.organizationId}</code> : "—"}</dd>
            <dt className="muted">Branch ID</dt><dd>{selected.branchId ? <code>{selected.branchId}</code> : "—"}</dd>
            <dt className="muted">Correlation ID</dt><dd><code>{selected.correlationId}</code></dd>
            <dt className="muted">Occurred At</dt><dd>{formatTimestamp(selected.occurredAt)} (<code>{selected.occurredAt}</code>)</dd>
            <dt className="muted">Recorded At</dt><dd>{formatTimestamp(selected.recordedAt)} (<code>{selected.recordedAt}</code>)</dd>
          </dl>
        </section>
      ) : null}
    </div>
  );
}
