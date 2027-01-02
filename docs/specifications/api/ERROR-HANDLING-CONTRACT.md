# Error Handling Contract — v1

**Status:** IMPLEMENTED for the shared platform contract (`platform-error-contract`), with per-service domain advices migrating in phases P1→P4. API Gateway technology remains OPEN ([Open Decisions](../../decisions/open-decisions.md)).

## 1. Wire format: RFC 9457 `application/problem+json`

Every HTTP error produced by a service uses `Content-Type: application/problem+json` and the RFC 9457 `Problem Detail` member set. RFC 9457 requirements are preserved verbatim:

- **MUST**: `type` (URI identifying the problem type), `status` (HTTP status code), `title` (short human-readable summary). A `detail` member, when present, **MUST** be a fixed, safe explanation — never a raw upstream response body, SQL error, stack trace, token, or secret.
- **SHOULD**: `instance` (URI path/reference of the occurrence).
- **MUST NOT**: treat `type`, `code`, `correlationId`, `traceId`, `retryable`, or `details` as interchangeable. RFC 9457 defines `type`/`status`/`title`/`detail`/`instance`; the remaining fields are **local extensions** owned by this repository.

Example (`503` from a dependency outage):

```json
{
  "type": "https://problems.core-banking.internal/v1/internal/dependency-unavailable",
  "title": "Service Unavailable",
  "status": 503,
  "detail": "A required dependency is temporarily unavailable.",
  "instance": "/v1/accounts/123",
  "code": "INTERNAL.DEPENDENCY_UNAVAILABLE",
  "correlationId": "9d1089a3-5db3-4f1a-a230-0d8ca592b6fb",
  "traceId": "6b2cc5858693588a87f778efa79effb0",
  "retryable": true
}
```

`type` is derived deterministically from `code` by `BankingProblems.typeUri`: lowercase, `.`→`/`, `_`→`-` under `https://problems.core-banking.internal/v1/`. `type` is the primary machine-readable identity; `code` is a local extension kept for the compatibility bridge below.

### Compatibility bridge (Option B)

The 4-field envelope in [API Contracts](./API-CONTRACTS.md) (`code`, `message`, `correlationId`, `details`) remains a **compatibility bridge** for existing clients during migration, not a new standard:

| Existing envelope field | RFC 9457 + extension equivalent |
|---|---|
| `code` | `code` extension (mirrors `type` identity) |
| `message` | `detail` (fixed safe message) |
| `correlationId` | `correlationId` extension |
| `details` | `details` extension (omitted when empty) |

A gateway/BFF **MUST NOT** swallow, rewrite, or replace a domain `type`/`code`/`status`; it may forward the problem body unchanged or adapt only the envelope shape for legacy clients while preserving status and machine-readable identity.

## 2. Error-code catalog v1

Shared codes live in `platform-error-contract/.../ErrorCodes.java`. They are identifiers shared across service boundaries only; domain exceptions stay in their owning service (no shared module holds business exceptions).

| `code` | Typical status | `retryable` | Classification | Meaning / contract |
|---|---|---|---|---|
| `COMMON.INVALID_CORRELATION_ID` | 400 | false | Client input | `X-Correlation-Id` does not match `[A-Za-z0-9._-]{1,64}`. |
| `COMMON.VALIDATION_FAILED` | 400 | false | Client input | Malformed/invalid request or MVC binding failure; fixed safe detail. |
| `COMMON.NOT_FOUND` | 404 | false | Client input | Resource absent or not visible (generic fallback; domain advices emit domain-specific codes). |
| `COMMON.INTERNAL_ERROR` | 500 | false | Technical failure | Unhandled exception; logged server-side with `correlationId`, never echoed to caller. |
| `AUTH.INVALID_TOKEN` | 401 | false | Authentication | Missing/invalid/expired bearer token; includes `WWW-Authenticate: Bearer realm="core-banking", error="invalid_token"` per RFC 9110 §15.5.3 / RFC 6750 §3. |
| `AUTH.ACCESS_DENIED` | 403 | false | Authorization | Authenticated principal lacks permission/scope for the operation. **Never** report as 401. |
| `INTERNAL.SERVICE_IDENTITY_REJECTED` | 503 | false | Technical failure (fail-fast) | Configured service identity rejected (401/403) or token unobtainable; **not** an ambiguous financial outcome. |
| `INTERNAL.DEPENDENCY_UNAVAILABLE` | 503 | true (only when safe) | Technical failure | Dependency unavailable with no confirmed side effect. Never used to assert a definitive financial rejection. |
| `INTERNAL.OUTCOME_UNKNOWN` | 503 / 202 | false | Unknown outcome | Side effect may have occurred; transfer/payment remains `PROCESSING`/`UNRESOLVED` and requires reconciliation, not blind retry. |

Domain-specific `type`s are defined by their owning context (e.g. `LEDGER.INSUFFICIENT_FUNDS` 422, `PARTY.STALE_PARTY_VERSION` 409, `ACCOUNT.IDEMPOTENCY_CONFLICT` 409, `CORPORATE.MAKER_CHECKER_VIOLATION` 403). They follow the same `<DOMAIN>.<REASON>` convention and RFC 9457 mapping.

### Classification rules

1. **Authentication (401)** vs **authorization (403)** are distinct. Missing/invalid token is 401 with `WWW-Authenticate`; valid token lacking permission is 403.
2. **Business rejection** (definite, verified: insufficient funds, invalid state, policy denial) is a stable 4xx/422 with a domain `type`. It is never retried blindly.
3. **Technical failure** (connection/timeout before any accepted write) is 503 with safe message. Retries are allowed only with the same idempotency key and operation payload.
4. **Unknown outcome** (timeout after dispatch, dependency unreachable after submit) MUST NOT be mapped to definitive failure. Preserve `PROCESSING` / `UNRESOLVED`, record `outcomeSource`, and reconcile against the owner of truth.
5. **Ledger invariants**: posting is atomic; Debit = Credit; no blind retry of financial commands; fail-fast on rejected service identity before any state transition.

## 3. Correlation, tracing and MDC contract

`CorrelationIdFilter` (auto-registered once per service, order `HIGHEST_PRECEDENCE + 5`, before Spring Security) enforces:

- Accept `X-Correlation-Id` matching `[A-Za-z0-9._-]{1,64}`; generate a UUID when absent; reject malformed values with 400 `COMMON.INVALID_CORRELATION_ID`.
- Publish the same value to the request attribute `CorrelationContext.REQUEST_ATTRIBUTE`, SLF4J MDC key `correlationId`, and response header `X-Correlation-Id`.
- Propagate to synchronous downstream calls (`X-Correlation-Id`) and events.
- Structured JSON request log with `correlationId`, `serviceName`, `traceId`, `spanId`, `httpMethod`, `httpPath`, `httpStatus`, `durationMs`. `traceId`/`spanId` are populated by `micrometer-tracing-bridge-brave` with `management.tracing.propagation.type=w3c`; no custom tracing library dependency is introduced.
- Populate `correlationId` and `traceId` in error bodies, including 401/403 servlet entry points.

HTTP client timeouts are uniform across services: `spring.http.client.connect-timeout: 2s`, `spring.http.client.read-timeout: 3s`; custom `RestTemplate`/`RestClient` factories enforce the same 2s/3s bounds.

## 4. Layering and ownership

- `platform-error-contract` provides **contracts and helpers only** (`ErrorCodes`, `BankingProblems`, `ProblemJson`, `CorrelationContext`, `CorrelationIdFilter`, `BankingProblemAdvice`, `BankingSecurityProblemAdvice`, `ProblemAuthenticationEntryPoint`, `ProblemAccessDeniedHandler`, auto-configuration).
- Local domain exceptions and local `@RestControllerAdvice` classes stay in each bounded context; the shared fallback advice is ordered last so domain codes win.
- All 12 secured service `SecurityFilterChain` configurations install the shared 401/403 problem handlers via `exceptionHandling()`.
- No API gateway or BFF swallowing/rewriting of domain errors; `frontend/apps/internet-banking/src/lib/backend-api.ts` passes error status/body through.

## 5. Migration phases (Option D)

- **P0** — financial error classification, data-leak removal, timeouts, correlation propagation (implemented).
- **P1** — shared RFC 9457 contract, security 401/403 handlers, MDC/tracing, code catalog v1, compatibility bridge (implemented; local domain advices migrate in P2).
- **P2** — per-service domain exception/advice migration to RFC 9457 + BFF pass-through.
- **P3** — transaction boundaries, `UNKNOWN`/reconcile flows, idempotency race hardening, Ledger DB invariants and advisory lock on `reverse()`.
- **P4** — DLT replay/metrics, security gaps, SLO/alert targets and ADR updates.

Open decisions J1–J13 that affect public contracts, hosts, or behavior remain deferred to their owning reviews.
