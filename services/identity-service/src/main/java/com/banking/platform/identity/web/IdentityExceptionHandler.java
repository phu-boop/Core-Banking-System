package com.banking.platform.identity.web;

import com.banking.platform.error.contract.BankingProblems;
import com.banking.platform.identity.application.IdentityNotProvisionedException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class IdentityExceptionHandler {

    @ExceptionHandler(IdentityNotProvisionedException.class)
    public ResponseEntity<ProblemDetail> identityNotProvisioned(
            IdentityNotProvisionedException exception, HttpServletRequest request) {
        return BankingProblems.identityNotProvisioned(request);
    }
}
