"use client";

import { useState } from "react";
import { StatusBadge } from "@corebank/ui/status-badge";

const SERVICES = [
  "identity",
  "party",
  "branch",
  "corporate",
  "account",
  "ledger",
  "transfer",
  "payment",
  "audit",
  "notification",
  "reporting",
  "cash",
] as const;

type OpenApiDoc = {
  openapi?: string;
  info?: { title?: string; version?: string; description?: string };
  paths?: Record<string, Record<string, { summary?: string; operationId?: string }>>;
};

export function ApiDocsHubWorkspace() {
  const [selected, setSelected] = useState<string>("identity");
  const [doc, setDoc] = useState<OpenApiDoc | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function loadSpec(serviceName: string) {
    setSelected(serviceName);
    setLoading(true);
    setError(null);
    setDoc(null);
    try {
      const response = await fetch(`/api/api-docs/${serviceName}`, {
        credentials: "same-origin",
        cache: "no-store",
      });
      if (!response.ok) {
        setError(
          response.status === 503
            ? "api-docs-service (:8090) chưa chạy hoặc chưa cấu hình API_DOCS_SERVICE_BASE_URL."
            : `Không thể tải OpenAPI spec cho ${serviceName} (${response.status}).`,
        );
        return;
      }
      setDoc((await response.json()) as OpenApiDoc);
    } catch {
      setError("Tạm thời không kết nối được api-docs-service.");
    } finally {
      setLoading(false);
    }
  }

  const rows = doc?.paths
    ? Object.entries(doc.paths).flatMap(([path, methods]) =>
        Object.entries(methods).map(([method, op]) => ({
          method: method.toUpperCase(),
          path,
          summary: op?.summary ?? op?.operationId ?? "—",
        })),
      )
    : [];

  return (
    <div className="provisioning-stack">
      <section className="bank-panel" aria-labelledby="api-docs-picker-title">
        <div className="panel-heading">
          <h2 id="api-docs-picker-title">Chọn Microservice</h2>
          <StatusBadge tone="neutral">api-docs-service :8090</StatusBadge>
        </div>
        <div style={{ display: "flex", gap: 8, flexWrap: "wrap", padding: "0 22px 20px" }}>
          {SERVICES.map((name) => (
            <button
              key={name}
              type="button"
              className={selected === name && doc ? "bank-button" : "bank-button secondary"}
              disabled={loading}
              onClick={() => void loadSpec(name)}
            >
              {name}
            </button>
          ))}
        </div>
      </section>

      {error ? (
        <section className="bank-panel" role="alert">
          <div className="state-box"><p className="field-error" style={{ margin: 0 }}>{error}</p></div>
        </section>
      ) : null}

      {loading ? (
        <section className="bank-panel"><div className="state-box" role="status">Đang tải OpenAPI spec cho {selected}…</div></section>
      ) : doc ? (
        <section className="bank-panel" aria-labelledby="api-docs-table-title">
          <div className="panel-heading">
            <div>
              <h2 id="api-docs-table-title">{doc.info?.title ?? selected}</h2>
              <span className="muted-note">{`OpenAPI ${doc.openapi ?? "3.x"} · v${doc.info?.version ?? "—"}`}</span>
            </div>
            <StatusBadge tone="success">{`${rows.length} ENDPOINTS`}</StatusBadge>
          </div>
          <div className="data-table-scroll">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Method</th>
                  <th>Path</th>
                  <th>Mô tả</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={`${row.method}-${row.path}`}>
                    <td><StatusBadge tone={row.method === "GET" ? "success" : "warning"}>{row.method}</StatusBadge></td>
                    <td><code>{row.path}</code></td>
                    <td>{row.summary}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      ) : null}
    </div>
  );
}
