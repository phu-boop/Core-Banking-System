package com.banking.platform.error.contract;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;

/**
 * Security-specific RFC 9457 advice, loaded only when Spring Security is on the classpath.
 * Kept separate from {@link BankingProblemAdvice} so services without Spring Security never
 * introspect security exception types.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE - 1)
public class BankingSecurityProblemAdvice {

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> accessDenied(AccessDeniedException ex,
                                                      WebRequest request) {
        return BankingProblems.response(HttpStatus.FORBIDDEN, ErrorCodes.ACCESS_DENIED,
                "Forbidden", "Access to this operation is denied.",
                request.getDescription(false));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> authentication(AuthenticationException ex,
                                                        WebRequest request) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header("WWW-Authenticate",
                        "Bearer realm=\"core-banking\", error=\"invalid_token\"")
                .contentType(BankingProblems.PROBLEM_JSON)
                .body(BankingProblems.of(HttpStatus.UNAUTHORIZED, ErrorCodes.INVALID_TOKEN,
                        "Unauthorized", "A valid bearer access token is required.",
                        request.getDescription(false)));
    }
}
