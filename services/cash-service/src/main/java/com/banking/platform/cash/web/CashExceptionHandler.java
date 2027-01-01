package com.banking.platform.cash.web;

import com.banking.platform.cash.application.CashExceptions.CashConflictException;
import com.banking.platform.cash.application.CashExceptions.CashNotFoundException;
import com.banking.platform.cash.application.CashExceptions.InvalidCashException;
import com.banking.platform.cash.integration.IdentityPrincipalClient.IdentityServiceUnavailableException;
import com.banking.platform.error.contract.BankingProblems;
import com.banking.platform.error.contract.ErrorCodes;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class CashExceptionHandler {
    @ExceptionHandler(InvalidCashException.class)
    public ResponseEntity<ProblemDetail> invalid(InvalidCashException ex, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.UNPROCESSABLE_ENTITY, ex.code(),
                "Invalid cash operation", ex.getMessage(), request);
    }

    @ExceptionHandler(CashConflictException.class)
    public ResponseEntity<ProblemDetail> conflict(CashConflictException ex, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, ex.code(),
                "Cash operation conflict", ex.getMessage(), request);
    }

    @ExceptionHandler(CashNotFoundException.class)
    public ResponseEntity<ProblemDetail> notFound(CashNotFoundException ex, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.NOT_FOUND, "CASH.NOT_FOUND",
                "Not found", ex.getMessage(), request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> denied(AccessDeniedException ex, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.FORBIDDEN, ErrorCodes.ACCESS_DENIED,
                "Forbidden", "Access to this cash operation is denied.", request);
    }

    @ExceptionHandler(IdentityServiceUnavailableException.class)
    public ResponseEntity<ProblemDetail> identityDown(
            IdentityServiceUnavailableException ex, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.SERVICE_UNAVAILABLE,
                "AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE", "Service Unavailable",
                "Identity authorization validation is temporarily unavailable.", request, true);
    }
}
