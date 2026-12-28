package com.banking.platform.ledger.web;

import com.banking.platform.error.contract.BankingProblems;
import com.banking.platform.ledger.application.LedgerService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class LedgerExceptionHandler {
    @ExceptionHandler(LedgerService.InvalidJournalException.class)
    public ResponseEntity<ProblemDetail> invalid(LedgerService.InvalidJournalException exception,
                                                 HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.BAD_REQUEST, "LEDGER.INVALID_JOURNAL",
                "Invalid journal", exception.getMessage(), request);
    }

    @ExceptionHandler(LedgerService.UnbalancedJournalException.class)
    public ResponseEntity<ProblemDetail> unbalanced(LedgerService.UnbalancedJournalException exception,
                                                    HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.BAD_REQUEST, "LEDGER.UNBALANCED_JOURNAL",
                "Unbalanced journal", "Debit and credit totals must be equal.", request);
    }

    @ExceptionHandler(LedgerService.JournalNotFoundException.class)
    public ResponseEntity<ProblemDetail> notFound(LedgerService.JournalNotFoundException exception,
                                                  HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.NOT_FOUND, "LEDGER.JOURNAL_NOT_FOUND",
                "Journal not found", "The requested journal does not exist.", request);
    }

    @ExceptionHandler(LedgerService.JournalAlreadyReversedException.class)
    public ResponseEntity<ProblemDetail> reversed(LedgerService.JournalAlreadyReversedException exception,
                                                  HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "LEDGER.JOURNAL_ALREADY_REVERSED",
                "Journal already reversed", "The journal has already been reversed.", request);
    }

    @ExceptionHandler(LedgerService.InsufficientFundsException.class)
    public ResponseEntity<ProblemDetail> insufficientFunds(
            LedgerService.InsufficientFundsException exception, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.UNPROCESSABLE_ENTITY, "LEDGER.INSUFFICIENT_FUNDS",
                "Insufficient funds", "The source account has insufficient available balance.", request);
    }
}
