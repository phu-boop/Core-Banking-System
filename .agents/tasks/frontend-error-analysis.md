# Frontend Error Handling Analysis
## Integration target: RFC 9457 `problem+json` → Sonner toast notifications

---

## Summary answers

| # | Question | Answer |
|---|---|---|
| 1 | Frontend apps/packages | 3 apps (`internet-banking`, `admin-portal`, `teller-portal`) + 2 packages (`@corebank/ui`, `@corebank/api-contracts`) |
| 2 | HTTP client in internet-banking | Native `fetch` via Next.js API Route handlers (BFF pattern); no axios/ky |
| 3 | `backend-api.ts` RFC 9457 fields | Passes `type`, `code`, `title`, `detail`, `correlationId`, `traceId`, `retryable` |
| 4 | Sonner installed? | **No** — not in any `package.json`. No `<Toaster />` mounted anywhere |
| 5 | Current error display | Inline `<div class="state-box error" role="alert">` within each component; no toasts |
| 6 | Data-fetching library | Plain `fetch` inside `useEffect` hooks; no React Query / SWR |
| 7 | ErrorCodes.java codes | 9 codes — see section below |
| 8 | `backend-api.ts` full content | See section below |
| 9 | Existing error TS interfaces | `BackendProblem` and `BackendResult` in `backend-api.ts`; `TransferError` union in `retail-transfer-form.tsx` |
| 10 | Routing framework | **Next.js 16.4.6 App Router**; root layout at `src/app/layout.tsx` |

---

## 1. Frontend apps and packages

The monorepo root is `frontend/` with npm workspaces:

```
frontend/
├── apps/
│   ├── internet-banking/   name: "internet-banking"   port 3000
│   ├── admin-portal/       name: "admin-portal"        port 3001
│   └── teller-portal/      name: "teller-portal"       port 3002
└── packages/
    ├── ui/                 name: "@corebank/ui"
    └── api-contracts/      name: "@corebank/api-contracts"
```

The task concerns only `internet-banking`. The other apps have identical dependency stacks (no Sonner either).

---

## 2. HTTP client and BFF architecture

`internet-banking` uses Next.js App Router with a **BFF pattern**:

- **Server side** (`src/app/api/**/*.ts`): `callBackend()` from `src/lib/backend-api.ts` makes authenticated `fetch` calls to upstream Java services using the Bearer token from the session. These are Next.js Route Handlers.
- **Client side** (`src/components/*.tsx`): React client components call the BFF endpoints with plain `fetch` inside `useEffect` hooks. No React Query, no SWR, no interceptors layer.

There is no global HTTP middleware or interceptor. Each component handles its own fetch lifecycle independently.

---

## 3. `backend-api.ts` — full content and RFC 9457 handling

**File:** `frontend/apps/internet-banking/src/lib/backend-api.ts`

### Types defined

```typescript
export type BackendProblem = {
  type?: string;         // RFC 9457 type URI
  code?: string;         // domain error code e.g. "AUTH.ACCESS_DENIED"
  title?: string;        // human-readable title
  detail?: string;       // human-readable detail
  correlationId?: string; // from body or X-Correlation-Id header
  traceId?: string;
  retryable?: boolean;
};

export type BackendResult =
  | { ok: true; status: number; payload: unknown }
  | { ok: false; status: number; error: string; problem?: BackendProblem };
```

### What is forwarded through the BFF

`backendErrorBody()` serializes errors as:
```json
{ "error": "business_rejected", "problem": { "code": "ACCOUNT.INSUFFICIENT_FUNDS", "detail": "...", "retryable": false } }
```

The `problem` field is **present in BFF JSON responses** whenever the upstream returns `application/problem+json` with a `code` or `type` field. However, **no client component reads the `problem` field from fetch responses** — they only look at HTTP status codes to classify errors.

### RFC 9457 fields extracted by `readProblem()`

| Field | Source |
|---|---|
| `type` | JSON body `type` |
| `code` | JSON body `code` |
| `title` | JSON body `title` |
| `detail` | JSON body `detail` |
| `correlationId` | JSON body `correlationId` OR `X-Correlation-Id` header |
| `traceId` | JSON body `traceId` |
| `retryable` | JSON body `retryable` |

The guard requires at least `code` or `type` to be a string; otherwise `problem` is omitted.

---

## 4. Sonner status

**Not installed.** Neither `frontend/apps/internet-banking/package.json` nor `frontend/packages/ui/package.json` list Sonner as a dependency. No `<Toaster />` component is mounted anywhere. No `toast()` calls exist in any source file.

The root layout (`src/app/layout.tsx`) renders only `<html>` → `<body>` → `{children}` with no providers.

---

## 5. Current error display patterns

Errors are shown through two patterns:

### A. Full-panel state replacement (read operations)
When a data-loading fetch fails, the component replaces its entire output with a styled error section:
```tsx
<section className="bank-panel state-box error" role="alert">
  <strong>Không thể tải tài khoản</strong>
  <p>{message(state.status)}</p>
  <button … onClick={retry}>Tải lại</button>
</section>
```
Used by: `AccountDirectory`, `NotificationInbox`, `DashboardSummary`, `TransferLookup`.

### B. Inline error banner inside a form (mutations)
In `RetailTransferForm`, after a failed POST/reconcile, an error `<div>` appears inside the review panel alongside the form controls:
```tsx
{error ? (
  <div className="state-box error" role="alert">
    <strong>Không thể xác nhận yêu cầu</strong>
    <p>{errorCopy(error)}</p>
  </div>
) : null}
```

**Key gap:** Error text is a fixed Vietnamese string per error code. The richer RFC 9457 `detail` from the backend (`problem.detail`) is **never shown to the user** — it is forwarded in the BFF response body but ignored by all client components.

---

## 6. Data-fetching library

Plain browser `fetch` inside `useEffect` hooks with an `active` boolean guard against stale closures. No React Query, no SWR, no server actions for mutations (the transfer form calls a Route Handler via `fetch`, not a server action).

Mutation flow for transfers:
1. `RetailTransferForm` (client component) → `fetch("POST", "/api/transfers/internal", body, idempotencyKey)`
2. `src/app/api/transfers/internal/route.ts` (BFF Route Handler) → `callBackend(...)` → Transfer Service
3. Response flows back through BFF → client component reads HTTP status to classify error

---

## 7. ErrorCodes.java — all codes

File: `platform-error-contract/src/main/java/com/banking/platform/error/contract/ErrorCodes.java`

| Constant | Value |
|---|---|
| `INVALID_CORRELATION_ID` | `"COMMON.INVALID_CORRELATION_ID"` |
| `VALIDATION_FAILED` | `"COMMON.VALIDATION_FAILED"` |
| `NOT_FOUND` | `"COMMON.NOT_FOUND"` |
| `INTERNAL_ERROR` | `"COMMON.INTERNAL_ERROR"` |
| `INVALID_TOKEN` | `"AUTH.INVALID_TOKEN"` |
| `ACCESS_DENIED` | `"AUTH.ACCESS_DENIED"` |
| `SERVICE_IDENTITY_REJECTED` | `"INTERNAL.SERVICE_IDENTITY_REJECTED"` |
| `DEPENDENCY_UNAVAILABLE` | `"INTERNAL.DEPENDENCY_UNAVAILABLE"` |
| `OUTCOME_UNKNOWN` | `"INTERNAL.OUTCOME_UNKNOWN"` |

These are the **shared cross-service codes**. Domain-specific codes (e.g. `ACCOUNT.INSUFFICIENT_FUNDS`) are defined within individual services and not catalogued here. `notification-inbox.tsx` already hard-codes handling for `"INSUFFICIENT_FUNDS"` failure codes from notification payloads.

---

## 8. Existing TypeScript error type definitions

### In `backend-api.ts` (server-only)
- `BackendProblem` — the RFC 9457 shape extracted from upstream responses
- `BackendResult` — union of success/failure, `problem` is optional on failure

### In `retail-transfer-form.tsx` (client)
- `TransferError` — a string literal union mapping HTTP status codes to named error tokens: `"unauthorized" | "forbidden" | "not-found" | "conflict" | "business-rejected" | "validation-failed" | "configuration-missing" | "unavailable" | "invalid-response"`

No shared error type definitions exist in `@corebank/ui` or `@corebank/api-contracts`. The `BackendProblem` type is in a `"server-only"` file, so client components cannot import it directly.

---

## 9. Routing framework and root layout

**Next.js 16.4.6 App Router.**

Root layout: `frontend/apps/internet-banking/src/app/layout.tsx`

```tsx
export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="vi" suppressHydrationWarning>
      <body>{children}</body>
    </html>
  );
}
```

No providers, no global state, no context. The shell layout (`ChannelShell` from `@corebank/ui`) is composed per-page inside `InternetBankingShell`, not in the root layout.

---

## Conclusions and recommendations

### What needs to change to integrate Sonner

**1. Install Sonner in internet-banking**
Add `"sonner": "^1"` to `frontend/apps/internet-banking/package.json` dependencies. Sonner is a standalone package with no peer dependencies beyond React 18+.

**2. Mount `<Toaster />` in the root layout**
`src/app/layout.tsx` currently has no providers. Add Sonner's `<Toaster />` there. It must be a Client Component wrapper or use the `"use client"` directive since `<Toaster />` registers event listeners. The recommended pattern is a small wrapper:
```tsx
// src/components/toaster.tsx
"use client";
import { Toaster } from "sonner";
export function ToasterProvider() { return <Toaster position="top-right" richColors />; }
```
Then add `<ToasterProvider />` to `RootLayout`.

**3. Expose `problem` detail from BFF responses to client components**
Currently the BFF forwards `{ error, problem }` in JSON responses, but client components only look at HTTP status codes. Each component's `fetch` call needs to read `payload.problem?.detail` and `payload.problem?.code` to populate toast content.

Recommended: add a small shared helper (in a non-`server-only` file, e.g., `src/lib/api-error.ts`) that parses the BFF error shape:
```typescript
// Not server-only — safe to import in client components
export type ApiProblem = { code?: string; detail?: string; retryable?: boolean };
export type ApiError = { error: string; problem?: ApiProblem };
export function parseApiError(payload: unknown): ApiError | null { … }
```

**4. Toast strategy by error class**

| Error class | Current UI | Recommended toast |
|---|---|---|
| `unauthorized` (401) | Panel replacement + re-login button | `toast.error("Phiên hết hạn")` + keep panel for re-login CTA |
| `forbidden` (403) | Panel replacement | `toast.error("Không có quyền truy cập")` — do not replace panel for read ops |
| `business-rejected` (422) | Inline banner | `toast.error(problem.detail ?? "Yêu cầu bị từ chối")` — show `problem.detail` if present |
| `validation-failed` (400) | Inline banner | `toast.warning(problem.detail ?? "Thông tin không hợp lệ")` |
| `conflict` (409) | Inline banner | `toast.warning("Yêu cầu trùng lặp")` |
| `unavailable` / `invalid-response` | Inline banner with retry | `toast.error(…)` + keep retry button in panel |
| `not-found` | Panel replacement | `toast.error("Không tìm thấy tài khoản/giao dịch")` |

For mutations (`sendTransfer`, `reconcile`, `markRead`): replace or augment the inline error banner with a toast — the banner already carries context (retryable language), so the toast adds the `problem.detail` from the backend without replacing the banner.

For read operations (data-loading `useEffect`): toast is a supplement; the existing panel replacement still makes sense for empty states.

**5. Show `correlationId` in error toasts for support**
`BackendProblem.correlationId` is available in BFF responses. Including it in toast descriptions (e.g. `Mã tra cứu: abc123`) helps users report errors to support. Sonner's `description` prop is the right slot.

**6. `retryable` flag**
`BackendProblem.retryable` is already forwarded by the BFF. When `retryable: true`, the toast/banner copy should say "thử lại" is safe. When `retryable: false` (e.g. `business-rejected`), suppress the retry button.

### What does NOT need to change
- `backend-api.ts` — already extracts all RFC 9457 fields correctly.
- The BFF Route Handlers — `backendErrorBody()` already forwards `problem` in JSON responses.
- `@corebank/api-contracts` — no error types needed there.
- Error code detection logic in `retail-transfer-form.tsx` `parseError()` — it maps HTTP status to string tokens correctly; Sonner integration adds a display layer on top, not a replacement.

### Scope of change
The work is confined to `frontend/apps/internet-banking/src/`:
- `app/layout.tsx` — add `<ToasterProvider />`
- new file `components/toaster.tsx` — Sonner wrapper
- new file `lib/api-error.ts` — client-safe BFF error parser
- `components/retail-transfer-form.tsx` — call `toast()` in `sendTransfer()` and `reconcile()` on error
- `components/account-directory.tsx`, `components/notification-inbox.tsx`, `components/dashboard-summary.tsx`, `components/transfer-lookup.tsx` — optionally supplement panel errors with toasts for mutation-like operations (mark-read)
- `package.json` — add `sonner` dependency
