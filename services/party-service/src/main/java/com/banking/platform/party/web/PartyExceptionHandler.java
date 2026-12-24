package com.banking.platform.party.web;

import com.banking.platform.error.contract.BankingProblems;
import com.banking.platform.party.application.PartyService.IdempotencyConflictException;
import com.banking.platform.party.application.PartyService.IdempotencyInProgressException;
import com.banking.platform.party.application.PartyService.InvalidPartyException;
import com.banking.platform.party.application.PartyService.PartyNotFoundException;
import com.banking.platform.party.application.PartyService.StalePartyVersionException;
import com.banking.platform.party.integration.IdentityServiceUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class PartyExceptionHandler {
    @ExceptionHandler(PartyNotFoundException.class)
    public ResponseEntity<ProblemDetail> notFound(PartyNotFoundException exception,
                                                  HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.NOT_FOUND, "PARTY.NOT_FOUND",
                "Party not found", "The requested party does not exist or is not visible.", request);
    }

    @ExceptionHandler(InvalidPartyException.class)
    public ResponseEntity<ProblemDetail> invalid(InvalidPartyException exception,
                                                 HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.UNPROCESSABLE_ENTITY, "PARTY.INVALID_PARTY",
                "Invalid party", exception.getMessage(), request);
    }

    @ExceptionHandler(StalePartyVersionException.class)
    public ResponseEntity<ProblemDetail> stale(StalePartyVersionException exception,
                                               HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "PARTY.STALE_VERSION",
                "Stale party version", "The party was modified by another request.", request);
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ProblemDetail> idempotencyConflict(IdempotencyConflictException exception,
                                                             HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "PARTY.IDEMPOTENCY_CONFLICT",
                "Idempotency conflict", "The idempotency key was reused with a different payload.", request);
    }

    @ExceptionHandler(IdempotencyInProgressException.class)
    public ResponseEntity<ProblemDetail> idempotencyInProgress(
            IdempotencyInProgressException exception, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "PARTY.IDEMPOTENCY_IN_PROGRESS",
                "Idempotency in progress", "The original request is still being processed.", request);
    }

    @ExceptionHandler(IdentityServiceUnavailableException.class)
    public ResponseEntity<ProblemDetail> identityUnavailable(
            IdentityServiceUnavailableException exception, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.SERVICE_UNAVAILABLE,
                "AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE", "Service Unavailable",
                "Identity authorization validation is temporarily unavailable.", request, true);
    }
}
