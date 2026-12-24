package com.banking.platform.error.contract;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.server.ResponseStatusException;

/**
 * Fallback RFC 9457 advice applied to every service. Ordered last so local domain advices
 * (specific business codes) always win; catches validation, MVC and unexpected failures so
 * nothing falls through to Spring Boot's generic /error response.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class BankingProblemAdvice extends ResponseEntityExceptionHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(BankingProblemAdvice.class);

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ProblemDetail> invalidArgument(IllegalArgumentException ex,
                                                         WebRequest request) {
        LOGGER.warn("Invalid request: {}, correlationId={}",
                ex.getClass().getSimpleName(), CorrelationContext.currentOrGenerated());
        return BankingProblems.response(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "Invalid request", "The request could not be processed.",
                request.getDescription(false));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> responseStatus(ResponseStatusException ex,
                                                        WebRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        boolean retryable = status == HttpStatus.BAD_GATEWAY
                || status == HttpStatus.SERVICE_UNAVAILABLE
                || status == HttpStatus.GATEWAY_TIMEOUT;
        return BankingProblems.response(status, codeForStatus(status),
                status.getReasonPhrase(),
                ex.getReason() != null ? ex.getReason() : status.getReasonPhrase(),
                request.getDescription(false), retryable, List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> unhandled(Exception ex, WebRequest request) {
        LOGGER.error("Unhandled exception: {}, correlationId={}",
                ex.getClass().getName(), CorrelationContext.currentOrGenerated(), ex);
        return BankingProblems.response(HttpStatus.INTERNAL_SERVER_ERROR,
                ErrorCodes.INTERNAL_ERROR, "Internal server error",
                "The request could not be completed.", request.getDescription(false));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, @Nullable Object body,
                                                              HttpHeaders headers,
                                                              org.springframework.http.HttpStatusCode statusCode,
                                                              WebRequest request) {
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        boolean retryable = status == HttpStatus.BAD_GATEWAY
                || status == HttpStatus.SERVICE_UNAVAILABLE
                || status == HttpStatus.GATEWAY_TIMEOUT;
        String detail = status == HttpStatus.METHOD_NOT_ALLOWED
                && ex instanceof HttpRequestMethodNotSupportedException methodEx
                ? "Supported methods: " + methodEx.getSupportedHttpMethods()
                : status.getReasonPhrase();
        ProblemDetail problem = BankingProblems.of(status, codeForStatus(status),
                status.getReasonPhrase(), detail, request.getDescription(false),
                retryable, List.of());
        headers.setContentType(BankingProblems.PROBLEM_JSON);
        return super.handleExceptionInternal(ex, problem, headers, statusCode, request);
    }

    private static String codeForStatus(HttpStatus status) {
        return switch (status) {
            case UNAUTHORIZED -> ErrorCodes.INVALID_TOKEN;
            case FORBIDDEN -> ErrorCodes.ACCESS_DENIED;
            case NOT_FOUND -> ErrorCodes.NOT_FOUND;
            case BAD_GATEWAY, SERVICE_UNAVAILABLE, GATEWAY_TIMEOUT ->
                    ErrorCodes.DEPENDENCY_UNAVAILABLE;
            default -> status.is4xxClientError()
                    ? ErrorCodes.VALIDATION_FAILED : ErrorCodes.INTERNAL_ERROR;
        };
    }
}
