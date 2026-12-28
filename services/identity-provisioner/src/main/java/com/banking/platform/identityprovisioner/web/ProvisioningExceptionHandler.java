package com.banking.platform.identityprovisioner.web;

import com.banking.platform.error.contract.BankingProblems;
import com.banking.platform.identityprovisioner.application.ProvisioningException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ProvisioningExceptionHandler {
    @ExceptionHandler(ProvisioningException.class)
    public ResponseEntity<ProblemDetail> handle(ProvisioningException exception,
                                                HttpServletRequest request) {
        HttpStatus status = exception.status();
        return BankingProblems.response(status, exception.code(), status.getReasonPhrase(),
                exception.getMessage(), request, status == HttpStatus.SERVICE_UNAVAILABLE);
    }
}
