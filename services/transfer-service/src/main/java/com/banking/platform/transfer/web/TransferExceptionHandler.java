package com.banking.platform.transfer.web;

import com.banking.platform.error.contract.BankingProblems;
import com.banking.platform.error.contract.ErrorCodes;
import com.banking.platform.transfer.application.TransferExceptions;
import com.banking.platform.transfer.integration.IdentityServiceUnavailableException;
import com.banking.platform.transfer.integration.ServiceIdentityRejectedException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class TransferExceptionHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(TransferExceptionHandler.class);

    @ExceptionHandler(ServiceIdentityRejectedException.class)
    ResponseEntity<ProblemDetail> serviceIdentityRejected(ServiceIdentityRejectedException ex,
                                                          HttpServletRequest request) {
        LOGGER.error("Service identity rejection requires operational attention, upstreamStatus={}",
                ex.statusCode(), ex);
        return BankingProblems.response(HttpStatus.SERVICE_UNAVAILABLE,
                "INTERNAL.SERVICE_IDENTITY_REJECTED", "Service Unavailable",
                "The configured service identity was rejected by a dependency.", request);
    }

    @ExceptionHandler(TransferExceptions.NotFoundException.class)
    ResponseEntity<ProblemDetail> notFound(TransferExceptions.NotFoundException ex,
                                           HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.NOT_FOUND, "TRANSFER.NOT_FOUND",
                "Transfer not found", "The requested transfer does not exist.", request);
    }

    @ExceptionHandler(TransferExceptions.ConflictException.class)
    ResponseEntity<ProblemDetail> conflict(TransferExceptions.ConflictException ex,
                                           HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "TRANSFER.CONFLICT",
                "Transfer conflict", ex.getMessage(), request);
    }

    @ExceptionHandler(TransferExceptions.ValidationException.class)
    ResponseEntity<ProblemDetail> validation(TransferExceptions.ValidationException ex,
                                             HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.BAD_REQUEST, "TRANSFER.VALIDATION_FAILED",
                "Invalid transfer request", ex.getMessage(), request);
    }

    @ExceptionHandler(UnsupportedOperationException.class)
    ResponseEntity<ProblemDetail> unsupported(UnsupportedOperationException ex,
                                              HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "TRANSFER.UNSUPPORTED_OPERATION",
                "Unsupported operation", ex.getMessage(), request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> accessDenied(AccessDeniedException ex,
                                               HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.FORBIDDEN, ErrorCodes.ACCESS_DENIED,
                "Forbidden", "Access to this operation is denied.", request);
    }

    @ExceptionHandler(IdentityServiceUnavailableException.class)
    ResponseEntity<ProblemDetail> identityUnavailable(IdentityServiceUnavailableException ex,
                                                      HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.SERVICE_UNAVAILABLE,
                "AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE", "Service Unavailable",
                "Identity authorization validation is temporarily unavailable.", request, true);
    }
}
