package com.banking.platform.error.contract;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

/**
 * Factory for RFC 9457 problem responses with disciplined local extensions.
 *
 * <p>{@code type} is the primary machine-readable identifier (RFC 9457 §3.1.1);
 * {@code code} is a compatibility extension for existing clients that read the
 * {@code docs/api/API-CONTRACTS.md} 4-field envelope. {@code detail} MUST be a fixed,
 * safe message supplied by the service — never a raw upstream body, SQL error or stack trace
 * (RFC 9457 §5, OWASP Error Handling Cheat Sheet).
 */
public final class BankingProblems {
    public static final String TYPE_BASE = "https://problems.core-banking.internal/v1/";
    public static final MediaType PROBLEM_JSON = MediaType.parseMediaType("application/problem+json");

    private BankingProblems() {}

    public static ProblemDetail of(HttpStatus status, String code, String title,
                                   String detail, String instance) {
        return of(status, code, title, detail, instance, false, List.of());
    }

    public static ProblemDetail of(HttpStatus status, String code, String title,
                                   String detail, String instance, boolean retryable,
                                   List<Map<String, Object>> details) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setType(typeUri(code));
        problem.setTitle(title);
        problem.setDetail(detail);
        if (instance != null && !instance.isBlank()) {
            problem.setInstance(URI.create(instance));
        }
        problem.setProperty("code", code);
        problem.setProperty("correlationId", CorrelationContext.currentOrGenerated());
        String traceId = MDC.get("traceId");
        if (traceId != null && !traceId.isBlank()) {
            problem.setProperty("traceId", traceId);
        }
        problem.setProperty("retryable", retryable);
        if (!details.isEmpty()) {
            problem.setProperty("details", details);
        }
        return problem;
    }

    public static ResponseEntity<ProblemDetail> response(HttpStatus status, String code,
                                                         String title, String detail,
                                                         String instance) {
        return response(status, code, title, detail, instance, false, List.of());
    }

    public static ResponseEntity<ProblemDetail> response(HttpStatus status, String code,
                                                         String title, String detail,
                                                         String instance, boolean retryable,
                                                         List<Map<String, Object>> details) {
        return ResponseEntity.status(status)
                .contentType(PROBLEM_JSON)
                .body(of(status, code, title, detail, instance, retryable, details));
    }

    /** Convenience overload for local domain advices that have an {@link HttpServletRequest}. */
    public static ResponseEntity<ProblemDetail> response(HttpStatus status, String code,
                                                         String title, String detail,
                                                         HttpServletRequest request) {
        return response(status, code, title, detail,
                request == null ? null : request.getRequestURI(), false, List.of());
    }

    /** Convenience overload for local domain advices that need a retryable hint. */
    public static ResponseEntity<ProblemDetail> response(HttpStatus status, String code,
                                                         String title, String detail,
                                                         HttpServletRequest request,
                                                         boolean retryable) {
        return response(status, code, title, detail,
                request == null ? null : request.getRequestURI(), retryable, List.of());
    }

    /** Convenience factory for AUTH.IDENTITY_NOT_PROVISIONED (HTTP 403). */
    public static ResponseEntity<ProblemDetail> identityNotProvisioned(HttpServletRequest request) {
        return response(HttpStatus.FORBIDDEN, ErrorCodes.IDENTITY_NOT_PROVISIONED,
                "Identity not provisioned",
                "The authenticated identity does not have an active mapping.",
                request);
    }

    /** Adds correlation/trace extensions to ProblemDetail created by Spring's MVC handlers. */
    public static ProblemDetail enrich(ProblemDetail problem) {
        problem.setProperty("code", problem.getType() != null
                ? problem.getType().toString() : ErrorCodes.INTERNAL_ERROR);
        problem.setProperty("correlationId", CorrelationContext.currentOrGenerated());
        String traceId = MDC.get("traceId");
        if (traceId != null && !traceId.isBlank()) {
            problem.setProperty("traceId", traceId);
        }
        problem.setProperty("retryable", false);
        return problem;
    }

    public static URI typeUri(String code) {
        return URI.create(TYPE_BASE + code.toLowerCase(Locale.ROOT)
                .replace('.', '/').replace('_', '-'));
    }
}
