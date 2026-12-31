"use client";

import { useState } from "react";
import {
  parsePartyLookupResponse,
  partyLookupErrorMessage,
  requestPartyLookupBff,
} from "@corebank/api-contracts/party-lookup";
import type { PartySummary } from "@corebank/api-contracts/party-lookup";

type Props = {
  value: string;
  onChange: (partyId: string) => void;
  label?: string;
  required?: boolean;
};

export function CustomerLookupInput({
  value,
  onChange,
  label = "Party ID (tìm theo tên/mã KH trong chi nhánh hoặc nhập UUID)",
  required = true,
}: Props) {
  const [query, setQuery] = useState("");
  const [searching, setSearching] = useState(false);
  const [results, setResults] = useState<PartySummary[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [selectedName, setSelectedName] = useState<string | null>(null);

  async function handleSearch() {
    if (searching) return;
    setSearching(true);
    setError(null);
    try {
      const params = new URLSearchParams({
        partyType: "INDIVIDUAL",
        status: "ACTIVE",
        limit: "10",
      });
      if (query.trim()) params.set("q", query.trim());

      const response = await requestPartyLookupBff(`/api/customers/lookup?${params.toString()}`);
      if (!response.ok) {
        setResults(null);
        setError(partyLookupErrorMessage(response.error));
        return;
      }
      const parsed = parsePartyLookupResponse(response.payload);
      if (!parsed) {
        setResults(null);
        setError(partyLookupErrorMessage("invalid_response"));
        return;
      }
      setResults(parsed.items);
    } finally {
      setSearching(false);
    }
  }

  return (
    <div style={{ display: "grid", gap: 8 }}>
      <label>
        {label} {required ? <span aria-hidden="true">*</span> : null}
        <input
          required={required}
          value={value}
          onChange={(e) => {
            onChange(e.target.value);
            setSelectedName(null);
          }}
          placeholder="c1000000-0000-4000-8000-000000000001"
        />
      </label>

      {selectedName ? (
        <p className="muted-note" role="status">
          Đã chọn: <strong>{selectedName}</strong> (<code>{value.slice(0, 8)}…</code>)
        </p>
      ) : null}

      <div style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
        <input
          aria-label="Tìm khách hàng trong chi nhánh"
          onChange={(e) => setQuery(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter") {
              e.preventDefault();
              void handleSearch();
            }
          }}
          placeholder="Tìm theo tên hoặc đầu UUID…"
          style={{ flex: "1 1 220px" }}
          type="search"
          value={query}
        />
        <button
          className="bank-button secondary"
          disabled={searching}
          onClick={() => void handleSearch()}
          type="button"
        >
          {searching ? "Đang tìm…" : "Tìm khách hàng"}
        </button>
      </div>

      {error ? <p className="field-error" role="alert">{error}</p> : null}

      {results !== null ? (
        results.length === 0 ? (
          <p className="muted-note">Không tìm thấy khách hàng cá nhân ACTIVE phù hợp trong chi nhánh.</p>
        ) : (
          <div style={{ display: "grid", gap: 4, border: "1px solid var(--border, #d8dee6)", borderRadius: 6, padding: 8 }}>
            {results.map((item) => (
              <button
                key={item.partyId}
                onClick={() => {
                  onChange(item.partyId);
                  setSelectedName(item.displayName);
                  setResults(null);
                  setError(null);
                }}
                style={{
                  textAlign: "left",
                  padding: "6px 8px",
                  border: "1px solid transparent",
                  borderRadius: 4,
                  background: "transparent",
                  cursor: "pointer",
                  display: "flex",
                  justifyContent: "space-between",
                  gap: 12,
                }}
                type="button"
              >
                <span><strong>{item.displayName}</strong></span>
                <code style={{ opacity: 0.75 }}>{item.partyId}</code>
              </button>
            ))}
          </div>
        )
      ) : null}
    </div>
  );
}
