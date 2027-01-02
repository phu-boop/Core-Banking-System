"use client";

import { useState, type FormEvent } from "react";
import {
  buildReportQuery,
  parseExportJob,
  parseReportResponse,
  reportingErrorMessage,
  requestReportingBff,
  type ExportFormat,
  type ExportJob,
  type ReportResponse,
  type ReportType,
} from "@corebank/api-contracts/reporting";
import { StatusBadge } from "@corebank/ui/status-badge";

function defaultDateRange() {
  const now = new Date();
  const weekAgo = new Date(now.getTime() - 7 * 24 * 60 * 60 * 1000);
  return {
    from: weekAgo.toISOString().slice(0, 16),
    to: now.toISOString().slice(0, 16),
  };
}

function toIsoInstant(localDateTime: string) {
  const date = new Date(localDateTime);
  return Number.isNaN(date.getTime()) ? "" : date.toISOString();
}

function formatTimestamp(value: string) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString("vi-VN");
}

export function ReportingWorkspace() {
  const initialRange = defaultDateRange();
  const [reportType, setReportType] = useState<ReportType>("ACCOUNT");
  const [from, setFrom] = useState(initialRange.from);
  const [to, setTo] = useState(initialRange.to);
  const [organizationId, setOrganizationId] = useState("");
  const [accountId, setAccountId] = useState("");
  const [branchId, setBranchId] = useState("");
  const [channel, setChannel] = useState("");
  const [pageSize, setPageSize] = useState("50");
  const [exportFormat, setExportFormat] = useState<ExportFormat>("CSV");

  const [report, setReport] = useState<ReportResponse | null>(null);
  const [exportJob, setExportJob] = useState<ExportJob | null>(null);
  const [exportHistory, setExportHistory] = useState<ExportJob[]>([]);
  const [loading, setLoading] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function runQuery(targetPage: number) {
    setError(null);
    const fromIso = toIsoInstant(from);
    const toIso = toIsoInstant(to);
    if (!fromIso || !toIso) {
      setError(reportingErrorMessage("validation_failed"));
      return;
    }
    setLoading(true);
    const parsedSize = Number.parseInt(pageSize, 10);
    const query = buildReportQuery({
      ...(organizationId.trim() ? { organizationId: organizationId.trim() } : {}),
      ...(accountId.trim() ? { accountId: accountId.trim() } : {}),
      ...(branchId.trim() ? { branchId: branchId.trim() } : {}),
      ...(channel.trim() ? { channel: channel.trim() } : {}),
      from: fromIso,
      to: toIso,
      page: targetPage,
      pageSize: Number.isFinite(parsedSize) ? parsedSize : 50,
    });
    const result = await requestReportingBff(`/api/reports/${reportType}?${query}`);
    setLoading(false);
    if (!result.ok) {
      setReport(null);
      setError(reportingErrorMessage(result.error, result.problem?.detail));
      return;
    }
    const parsed = parseReportResponse(result.payload);
    if (!parsed) {
      setReport(null);
      setError(reportingErrorMessage("invalid_response"));
      return;
    }
    setReport(parsed);
  }

  async function loadExportHistory(targetType: ReportType = reportType) {
    const result = await requestReportingBff(`/api/reports/${targetType}/exports?limit=20`);
    if (result.ok) {
      const payload = result.payload as { items?: ExportJob[] };
      setExportHistory(Array.isArray(payload.items) ? payload.items : []);
    }
  }

  function downloadRows(format: ExportFormat) {
    if (!report || report.rows.length === 0) return;
    let content = "";
    let mime = "application/json;charset=utf-8;";
    if (format === "JSON") {
      content = JSON.stringify(report.rows, null, 2);
    } else {
      mime = "text/csv;charset=utf-8;";
      const keys = Array.from(new Set(report.rows.flatMap((row) => Object.keys(row))));
      const esc = (raw: string) => {
        const neutralized = /^[=+\-@\t\r]/.test(raw) ? `'${raw}` : raw;
        return `"${neutralized.replaceAll('"', '""')}"`;
      };
      const lines = [
        keys.map(esc).join(","),
        ...report.rows.map((row) =>
          keys.map((k) => {
            const val = row[k];
            return esc(val === null || val === undefined ? "" : typeof val === "object" ? JSON.stringify(val) : String(val));
          }).join(","),
        ),
      ];
      content = `\uFEFF${lines.join("\n")}`;
    }
    const blob = new Blob([content], { type: mime });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `report-${report.reportType.toLowerCase()}-${new Date().toISOString().slice(0, 10)}.${format.toLowerCase()}`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    await runQuery(1);
  }

  async function handleExport() {
    setError(null);
    setExportJob(null);
    const fromIso = toIsoInstant(from);
    const toIso = toIsoInstant(to);
    if (!fromIso || !toIso) {
      setError(reportingErrorMessage("validation_failed"));
      return;
    }
    setExporting(true);
    const exportKey =
      typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
        ? `export-${crypto.randomUUID()}`
        : `export-${Date.now()}`;
    const result = await requestReportingBff(`/api/reports/${reportType}/exports`, {
      method: "POST",
      body: {
        exportKey,
        format: exportFormat,
        from: fromIso,
        to: toIso,
        ...(organizationId.trim() ? { organizationId: organizationId.trim() } : {}),
        ...(accountId.trim() ? { accountId: accountId.trim() } : {}),
        ...(branchId.trim() ? { branchId: branchId.trim() } : {}),
        ...(channel.trim() ? { channel: channel.trim() } : {}),
      },
    });
    setExporting(false);
    if (!result.ok) {
      setError(reportingErrorMessage(result.error, result.problem?.detail));
      return;
    }
    const parsed = parseExportJob(result.payload);
    if (!parsed) {
      setError(reportingErrorMessage("invalid_response"));
      return;
    }
    setExportJob(parsed);
    await loadExportHistory(reportType);
  }

  return (
    <div style={{ display: "grid", gap: "1.25rem" }}>
      <section className="panel" aria-labelledby="report-filter-heading">
        <div className="panel-header">
          <div>
            <h2 id="report-filter-heading">Truy vấn báo cáo projection</h2>
            <p className="muted">
              Dữ liệu báo cáo là read model có mốc <code>sourceWatermark</code> — không thay thế số dư authoritative từ Ledger.
              Khoảng thời gian tối đa 31 ngày.
            </p>
          </div>
        </div>
        <form onSubmit={handleSubmit} className="bank-form">
          <div style={{ display: "grid", gap: "0.9rem", gridTemplateColumns: "repeat(auto-fit, minmax(210px, 1fr))" }}>
            <label className="form-field">
              <span>Loại báo cáo</span>
              <select
                className="bank-input"
                value={reportType}
                onChange={(e) => setReportType(e.target.value as ReportType)}
              >
                <option value="ACCOUNT">ACCOUNT</option>
                <option value="TRANSACTION">TRANSACTION</option>
                <option value="AUDIT">AUDIT</option>
                <option value="OPERATIONAL">OPERATIONAL</option>
              </select>
            </label>
            <label className="form-field">
              <span>Từ thời điểm</span>
              <input className="bank-input" type="datetime-local" value={from} onChange={(e) => setFrom(e.target.value)} required />
            </label>
            <label className="form-field">
              <span>Đến thời điểm</span>
              <input className="bank-input" type="datetime-local" value={to} onChange={(e) => setTo(e.target.value)} required />
            </label>
            <label className="form-field">
              <span>Organization ID (tùy chọn)</span>
              <input className="bank-input" value={organizationId} onChange={(e) => setOrganizationId(e.target.value)} maxLength={255} />
            </label>
            <label className="form-field">
              <span>Account ID (tùy chọn)</span>
              <input className="bank-input" value={accountId} onChange={(e) => setAccountId(e.target.value)} maxLength={255} />
            </label>
            <label className="form-field">
              <span>Branch ID (tùy chọn)</span>
              <input className="bank-input" value={branchId} onChange={(e) => setBranchId(e.target.value)} maxLength={255} />
            </label>
            <label className="form-field">
              <span>Channel (tùy chọn)</span>
              <input className="bank-input" value={channel} onChange={(e) => setChannel(e.target.value)} maxLength={255} placeholder="ADMIN / TELLER / INTERNET_BANKING" />
            </label>
            <label className="form-field">
              <span>Số dòng / trang (1–100)</span>
              <input className="bank-input" type="number" min={1} max={100} value={pageSize} onChange={(e) => setPageSize(e.target.value)} />
            </label>
            <label className="form-field">
              <span>Định dạng export</span>
              <select
                className="bank-input"
                value={exportFormat}
                onChange={(e) => setExportFormat(e.target.value as ExportFormat)}
              >
                <option value="CSV">CSV</option>
                <option value="JSON">JSON</option>
              </select>
            </label>
          </div>
          <div style={{ display: "flex", gap: "0.75rem", marginTop: "1rem", flexWrap: "wrap" }}>
            <button className="bank-button" type="submit" disabled={loading}>
              {loading ? "Đang truy vấn..." : "Xem báo cáo"}
            </button>
            <button
              className="bank-button secondary"
              type="button"
              disabled={exporting}
              onClick={() => void handleExport()}
            >
              {exporting ? "Đang tạo job..." : `Tạo export ${exportFormat}`}
            </button>
            <button
              className="bank-button secondary"
              type="button"
              disabled={!report || report.rows.length === 0}
              onClick={() => downloadRows(exportFormat)}
            >
              {`Tải ngay (${exportFormat})`}
            </button>
            <button
              className="bank-button secondary"
              type="button"
              onClick={() => void loadExportHistory(reportType)}
            >
              Lịch sử export
            </button>
          </div>
        </form>
      </section>

      {error ? (
        <section className="panel" role="alert">
          <p className="field-error" style={{ margin: 0 }}>{error}</p>
        </section>
      ) : null}

      {exportJob ? (
        <section className="panel" role="status" aria-labelledby="export-job-heading">
          <div className="panel-header">
            <h2 id="export-job-heading">Yêu cầu Export đã ghi nhận</h2>
            <StatusBadge tone="success">{exportJob.status}</StatusBadge>
          </div>
          <dl style={{ display: "grid", gap: "0.5rem", gridTemplateColumns: "minmax(150px, 210px) 1fr", margin: 0 }}>
            <dt className="muted">Job ID</dt><dd><code>{exportJob.reportJobId}</code></dd>
            <dt className="muted">Export Key</dt><dd><code>{exportJob.exportKey}</code></dd>
            <dt className="muted">Loại / Định dạng</dt><dd>{exportJob.reportType} / {exportJob.format}</dd>
            <dt className="muted">Tạo lúc</dt><dd>{formatTimestamp(exportJob.createdAt)}</dd>
          </dl>
        </section>
      ) : null}

      {exportHistory.length > 0 ? (
        <section className="panel" aria-labelledby="export-history-heading">
          <div className="panel-header">
            <h2 id="export-history-heading">Lịch sử export jobs ({reportType})</h2>
          </div>
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Job ID</th>
                  <th>Export Key</th>
                  <th>Định dạng</th>
                  <th>Trạng thái</th>
                  <th>Thời điểm</th>
                </tr>
              </thead>
              <tbody>
                {exportHistory.map((job) => (
                  <tr key={job.reportJobId}>
                    <td><code>{job.reportJobId.slice(0, 8)}…</code></td>
                    <td><code>{job.exportKey}</code></td>
                    <td>{job.format}</td>
                    <td><StatusBadge tone="success">{job.status}</StatusBadge></td>
                    <td>{formatTimestamp(job.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      ) : null}

      <section className="panel" aria-labelledby="report-results-heading">
        <div className="panel-header">
          <div>
            <h2 id="report-results-heading">Kết quả projection</h2>
            {report ? (
              <p className="muted">
                Loại: <strong>{report.reportType}</strong> · {report.rows.length} dòng ·
                Generated: <code>{report.generatedAt}</code> ·
                Source watermark: <code>{report.sourceWatermark}</code>
              </p>
            ) : (
              <p className="muted">Chọn loại báo cáo và khoảng thời gian để truy vấn dữ liệu.</p>
            )}
          </div>
        </div>
        {!report ? (
          <p className="muted">Chưa có dữ liệu báo cáo.</p>
        ) : report.rows.length === 0 ? (
          <p className="muted">Không có dòng projection nào trong khoảng thời gian và bộ lọc đã chọn.</p>
        ) : (
          <pre style={{ overflowX: "auto", padding: "0.75rem", background: "rgba(0,0,0,0.03)", borderRadius: "0.5rem", margin: 0 }}>
            {JSON.stringify(report.rows, null, 2)}
          </pre>
        )}
      </section>
    </div>
  );
}
