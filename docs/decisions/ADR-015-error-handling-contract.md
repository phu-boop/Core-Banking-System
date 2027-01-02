# ADR-015 — RFC 9457 Error Handling Contract

| Field | Value |
|---|---|
| **Status** | ACCEPTED |
| **Date** | 2026-12-22 |
| **Deciders** | Project owner (approved in session 2026-12-22) |
| **Supersedes** | — |
| **Related** | ADR-010 (technical baseline), ADR-011 (secret management), ADR-013 (authorization) |

---

## Context

The audit conducted in December 2026 found 21 findings across the 14-service codebase:

- Nine independent `@RestControllerAdvice` classes returned inconsistent error shapes (some `{error, message}`, some bare strings, some Spring's default `{status, error, message, path}`).
- Seven services each maintained their own `CorrelationIdFilter` with incompatible header names.
- Twelve `SecurityFilterChain` beans returned HTML error pages for 401/403 instead of JSON.
- `reporting-service` had no `JwtDecoder` bean — it relied on Spring Boot's auto-configured decoder that accepts any issuer, skipped audience validation, and accepted HTTP issuer URIs in production.
- `transfer-service` had no terminal state for unresolved outcomes: a timeout or upstream 5xx left a transfer in `PROCESSING` permanently with no reconciliation path.
- No shared error code catalog existed, making client error handling brittle and service-specific.

The project needed a single, versioned error contract that all services emit and all clients can rely on.

## Decision

Adopt **RFC 9457 `application/problem+json`** as the platform error response format with a set of local extensions, delivered through a shared `platform-error-contract` Maven module that auto-configures for all services.

### Error response shape

```json
{
  "type": "https://banking.example.com/errors/auth/access-denied",
  "title": "Access Denied",
  "status": 403,
  "detail": "Insufficient scope for this operation",
  "instance": "/v1/transfers/abc123",
  "code": "AUTH.ACCESS_DENIED",
  "correlationId": "X-Correlation-Id header value",
  "traceId": "W3C traceparent trace-id segment",
  "retryable": false
}
```

Standard RFC 9457 fields (`type`, `title`, `status`, `detail`, `instance`) are supplemented by four local extensions:

| Extension field | Purpose |
|---|---|
| `code` | Machine-readable dot-namespaced error code from a versioned catalog (`ErrorCodes`). Clients use this for branching logic, not `title` or `detail`. |
| `correlationId` | Value of the `X-Correlation-Id` request header, propagated end-to-end. Absent if the request carried none. |
| `traceId` | W3C `traceparent` trace-id segment for log correlation. Present when distributed tracing is active. |
| `retryable` | Boolean. `true` means the caller may retry with the same request (rate limit, transient upstream failure). `false` means retry will not help without client-side change. |

### Shared module: `platform-error-contract`

A new Maven module at the reactor root (coordinates `com.banking.platform:platform-error-contract:0.1.0-SNAPSHOT`) auto-configures via Spring Boot's `AutoConfiguration.imports`:

- **`CorrelationIdFilter`** — extracts / generates `X-Correlation-Id`, stores in `CorrelationContext` (MDC + thread-local), and writes it to the response header.
- **`BankingProblemAdvice`** — `@RestControllerAdvice` that maps common Spring MVC and validation exceptions to RFC 9457 responses.
- **`BankingSecurityProblemAdvice`** — separate advice class for `AccessDeniedException` / `AuthenticationException`, isolated to avoid `NoClassDefFoundError` in services that have Spring Security on the classpath but whose `@RestControllerAdvice` is in a module that does not.
- **`ProblemAuthenticationEntryPoint`** / **`ProblemAccessDeniedHandler`** — replace Spring Security's default HTML error responses with RFC 9457 JSON for 401/403.
- **`ErrorContractAutoConfiguration`** — registers the above beans; `spring-security-web` and `spring-security-config` are `<optional>true</optional>` in the POM so the module is usable by `api-docs-service` and `service-template` which carry no security dependency.

`spring.mvc.problemdetails.enabled: true` is set in every service's `application.yml` to activate Spring's built-in RFC 9457 mapping for unhandled exceptions before the advice fires.

### JwtDecoder hardening

Every service that exposes protected endpoints must declare an explicit `JwtDecoder` bean that:

1. Builds from the service's `jwk-set-uri` configuration property (not Spring Boot's auto-detected issuer endpoint).
2. Validates the `iss` claim via `JwtValidators.createDefaultWithIssuer(issuerUri)`.
3. Validates that the `aud` claim contains the service-specific audience value.
4. Validates that `sub` is non-blank.

Services that previously omitted this bean (`reporting-service`) now declare it. The properties are bound through a typed `@ConfigurationProperties` record that rejects HTTP URIs in non-local profiles and fails fast on missing values at startup.

### Transfer `UNKNOWN` state

`TransferStatus.UNKNOWN` is added as the terminal state for outcomes that cannot be confirmed before the service's read-timeout. A `TransferReconcileScheduler` (disabled by default, opt-in via `transfer.reconcile.enabled: true`) drives resolution. This replaces the earlier pattern of leaving a transfer in `PROCESSING` indefinitely.

### Error code catalog

A versioned catalog is maintained in `docs/specifications/api/ERROR-HANDLING-CONTRACT.md`. Codes follow the pattern `<DOMAIN>.<SPECIFIC_ERROR>` (e.g., `AUTH.ACCESS_DENIED`, `TRANSFER.INSUFFICIENT_FUNDS`, `VALIDATION.CONSTRAINT_VIOLATION`). Clients branch on `code`, never on `title` or `detail`.

## Alternatives considered

| Option | Reason rejected |
|---|---|
| **A — Status quo** | Nine divergent handlers; HTML 401/403; no machine-readable codes; no shared contract. Not viable for multi-channel clients. |
| **B — Four-field envelope `{success, code, message, data}`** | Non-standard; requires all clients to implement custom parsing; incompatible with Spring's built-in `ProblemDetail` support. |
| **C — Pure RFC 9457 (no extensions)** | `type` + `status` alone are insufficient for client branching (e.g., `TRANSFER.INSUFFICIENT_FUNDS` vs `TRANSFER.DAILY_LIMIT_EXCEEDED` both map to 422). No `correlationId` breaks ops traceability. |
| **E — Gateway absorbs errors** | Swallowing upstream error detail at the gateway destroys debuggability and shifts error-contract responsibility to infrastructure. |
| **F — Shared business exceptions** | Sharing exception classes across services couples domain boundaries; rejected in favour of shared error codes (strings) only. |

## Consequences

**Positive:**
- Single error shape for all 14 services and all current/future clients.
- Machine-readable `code` field decouples client branching from human-readable messages.
- `correlationId` and `traceId` reduce mean time to diagnose across service boundaries.
- `retryable` flag prevents clients from re-driving non-retriable failures.
- Hardened `JwtDecoder` on every resource server closes audience-bypass and HTTP-issuer risks.

**Negative / trade-offs:**
- One additional Maven module in the reactor (acceptable; already justified by the duplication it removes).
- Services without Spring Security must not declare `BankingSecurityProblemAdvice` as a primary bean — handled by the conditional auto-configuration.
- The error code catalog must be kept in sync as new error conditions are added; this is a maintenance discipline commitment.

**Open:**
- Error code catalog governance (who approves new codes, versioning policy) is not established by this ADR.
- Internationalization of `title`/`detail` fields is deferred.
- Client SDK generation from the catalog is deferred.
