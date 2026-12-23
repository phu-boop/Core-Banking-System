package com.banking.platform.account.web;

import com.banking.platform.account.application.AccountService;
import com.banking.platform.account.integration.IdentityServiceUnavailableException;
import com.banking.platform.account.integration.LedgerBalanceClient;
import com.banking.platform.account.integration.PartyReferenceClient;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class AccountExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(AccountExceptionHandler.class);

    @ExceptionHandler(AccountService.InvalidAccountException.class)
    public ResponseEntity<Map<String, String>> invalid(AccountService.InvalidAccountException exception) {
        return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(AccountService.InvalidIdempotencyKeyException.class)
    public ResponseEntity<Map<String, String>> invalidIdempotencyKey(
            AccountService.InvalidIdempotencyKeyException exception) {
        return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(AccountService.IdempotencyConflictException.class)
    public ResponseEntity<Map<String, String>> idempotencyConflict(
            AccountService.IdempotencyConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(AccountService.IdempotencyInProgressException.class)
    public ResponseEntity<Map<String, String>> idempotencyInProgress(
            AccountService.IdempotencyInProgressException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(AccountService.DuplicateAccountException.class)
    public ResponseEntity<Map<String, String>> duplicate(AccountService.DuplicateAccountException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Account number already exists"));
    }

    @ExceptionHandler(AccountService.AccountNotFoundException.class)
    public ResponseEntity<Map<String, String>> notFound(AccountService.AccountNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(AccountService.InvalidAccountTransitionException.class)
    public ResponseEntity<Map<String, String>> transition(AccountService.InvalidAccountTransitionException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(AccountService.AccountOwnerNotEligibleException.class)
    public ResponseEntity<Map<String, String>> ownerNotEligible(
            AccountService.AccountOwnerNotEligibleException exception) {
        return ResponseEntity.unprocessableEntity().body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(IdentityServiceUnavailableException.class)
    public ResponseEntity<Map<String, String>> identityUnavailable(
            IdentityServiceUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "Identity Service is unavailable"));
    }

    @ExceptionHandler(PartyReferenceClient.PartyServiceUnavailableException.class)
    public ResponseEntity<Map<String, String>> partyUnavailable(
            PartyReferenceClient.PartyServiceUnavailableException exception,
            HttpServletRequest request) {
        String correlationId = request.getHeader("X-Correlation-ID");
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = "none";
        }
        Throwable cause = exception.getCause();
        log.error("Party reference validation unavailable; returning HTTP 503: causeType={}, correlationId={}",
                cause == null ? "none" : cause.getClass().getSimpleName(), correlationId);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "Party Service is unavailable"));
    }

    @ExceptionHandler(LedgerBalanceClient.LedgerBalanceUnavailableException.class)
    public ResponseEntity<Map<String, String>> ledgerUnavailable(
            LedgerBalanceClient.LedgerBalanceUnavailableException exception,
            HttpServletRequest request) {
        String correlationId = request.getHeader("X-Correlation-ID");
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = "none";
        }
        Throwable cause = exception.getCause();
        log.error("Ledger balance unavailable; returning HTTP 503: causeType={}, correlationId={}",
                cause == null ? "none" : cause.getClass().getSimpleName(), correlationId);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of("error", "Ledger Service is unavailable"));
    }
}
