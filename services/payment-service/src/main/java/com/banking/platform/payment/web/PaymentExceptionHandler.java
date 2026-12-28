package com.banking.platform.payment.web;

import com.banking.platform.error.contract.BankingProblems;
import com.banking.platform.payment.application.PaymentExceptions.ConflictException;
import com.banking.platform.payment.application.PaymentExceptions.NotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class PaymentExceptionHandler {
    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ProblemDetail> conflict(ConflictException ex, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "PAYMENT.CONFLICT",
                "Payment conflict", ex.getMessage(), request);
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ProblemDetail> notFound(NotFoundException ex, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.NOT_FOUND, "PAYMENT.NOT_FOUND",
                "Payment not found", "The requested payment does not exist.", request);
    }
}
