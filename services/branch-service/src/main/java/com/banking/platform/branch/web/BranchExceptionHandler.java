package com.banking.platform.branch.web;

import com.banking.platform.branch.application.BranchService.BranchNotFoundException;
import com.banking.platform.branch.application.BranchService.DuplicateBranchCodeException;
import com.banking.platform.branch.application.BranchService.InvalidBranchException;
import com.banking.platform.branch.application.BranchService.InvalidPageRequestException;
import com.banking.platform.branch.integration.IdentityServiceUnavailableException;
import com.banking.platform.error.contract.BankingProblems;
import com.banking.platform.error.contract.ErrorCodes;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class BranchExceptionHandler {
    @ExceptionHandler(BranchNotFoundException.class)
    public ResponseEntity<ProblemDetail> notFound(BranchNotFoundException exception,
                                                  HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.NOT_FOUND, "BRANCH.NOT_FOUND",
                "Branch not found", "The requested branch does not exist.", request);
    }

    @ExceptionHandler(InvalidBranchException.class)
    public ResponseEntity<ProblemDetail> invalid(InvalidBranchException exception,
                                                 HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.UNPROCESSABLE_ENTITY, "BRANCH.INVALID_BRANCH",
                "Invalid branch", exception.getMessage(), request);
    }

    @ExceptionHandler(DuplicateBranchCodeException.class)
    public ResponseEntity<ProblemDetail> duplicate(DuplicateBranchCodeException exception,
                                                   HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "BRANCH.CODE_EXISTS",
                "Branch code exists", "A branch with this code already exists.", request);
    }

    @ExceptionHandler(InvalidPageRequestException.class)
    public ResponseEntity<ProblemDetail> invalidPage(InvalidPageRequestException exception,
                                                     HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.BAD_REQUEST, "BRANCH.INVALID_PAGE",
                "Invalid page request", "page must be >= 0 and size between 1 and 100.", request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> invalidFilter(
            MethodArgumentTypeMismatchException exception, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.BAD_REQUEST, "BRANCH.INVALID_FILTER",
                "Invalid filter", "Invalid value for " + exception.getName(), request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> accessDenied(AccessDeniedException exception,
                                                      HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.FORBIDDEN, ErrorCodes.ACCESS_DENIED,
                "Forbidden", "Access to this operation is denied.", request);
    }

    @ExceptionHandler(IdentityServiceUnavailableException.class)
    public ResponseEntity<ProblemDetail> identityUnavailable(
            IdentityServiceUnavailableException exception, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.SERVICE_UNAVAILABLE,
                "AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE", "Service Unavailable",
                "Identity authorization validation is temporarily unavailable.", request, true);
    }
}
