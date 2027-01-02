package com.banking.platform.account.web;

import com.banking.platform.account.application.AccountLifecycleService;
import com.banking.platform.account.application.AccountOpeningAuthorizationService;
import com.banking.platform.account.application.AccountOpeningService;
import com.banking.platform.account.application.AccountService;
import com.banking.platform.account.integration.BranchReferenceClient;
import com.banking.platform.account.integration.IdentityServiceUnavailableException;
import com.banking.platform.account.integration.LedgerBalanceClient;
import com.banking.platform.account.integration.PartyReferenceClient;
import com.banking.platform.error.contract.BankingProblems;
import com.banking.platform.error.contract.ErrorCodes;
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
public class AccountExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(AccountExceptionHandler.class);

    @ExceptionHandler(AccountService.InvalidAccountException.class)
    public ResponseEntity<ProblemDetail> invalid(AccountService.InvalidAccountException exception,
                                                 HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.BAD_REQUEST, "ACCOUNT.INVALID_ACCOUNT",
                "Invalid account request", exception.getMessage(), request);
    }

    @ExceptionHandler(AccountService.InvalidIdempotencyKeyException.class)
    public ResponseEntity<ProblemDetail> invalidIdempotencyKey(
            AccountService.InvalidIdempotencyKeyException exception, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.BAD_REQUEST, "ACCOUNT.INVALID_IDEMPOTENCY_KEY",
                "Invalid idempotency key", "A valid Idempotency-Key is required.", request);
    }

    @ExceptionHandler(AccountService.IdempotencyConflictException.class)
    public ResponseEntity<ProblemDetail> idempotencyConflict(
            AccountService.IdempotencyConflictException exception, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "ACCOUNT.IDEMPOTENCY_CONFLICT",
                "Idempotency conflict", "The idempotency key was reused with a different payload.", request);
    }

    @ExceptionHandler(AccountService.IdempotencyInProgressException.class)
    public ResponseEntity<ProblemDetail> idempotencyInProgress(
            AccountService.IdempotencyInProgressException exception, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "ACCOUNT.IDEMPOTENCY_IN_PROGRESS",
                "Idempotency in progress", "The original request is still being processed.", request);
    }

    @ExceptionHandler(AccountService.DuplicateAccountException.class)
    public ResponseEntity<ProblemDetail> duplicate(AccountService.DuplicateAccountException exception,
                                                   HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "ACCOUNT.NUMBER_EXISTS",
                "Account number exists", "An account with this number already exists.", request);
    }

    @ExceptionHandler(AccountService.AccountNotFoundException.class)
    public ResponseEntity<ProblemDetail> notFound(AccountService.AccountNotFoundException exception,
                                                  HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.NOT_FOUND, "ACCOUNT.NOT_FOUND",
                "Account not found", "The requested account does not exist.", request);
    }

    @ExceptionHandler(AccountService.InvalidAccountTransitionException.class)
    public ResponseEntity<ProblemDetail> transition(
            AccountService.InvalidAccountTransitionException exception, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "ACCOUNT.INVALID_TRANSITION",
                "Invalid account transition", "The requested account status transition is not allowed.", request);
    }

    @ExceptionHandler(AccountService.AccountOwnerNotEligibleException.class)
    public ResponseEntity<ProblemDetail> ownerNotEligible(
            AccountService.AccountOwnerNotEligibleException exception, HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNT.OWNER_NOT_ELIGIBLE",
                "Account owner not eligible", "The referenced party is not an eligible active owner.", request);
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
                "Identity Service is unavailable.", request, true);
    }

    @ExceptionHandler(PartyReferenceClient.PartyServiceUnavailableException.class)
    public ResponseEntity<ProblemDetail> partyUnavailable(
            PartyReferenceClient.PartyServiceUnavailableException exception,
            HttpServletRequest request) {
        Throwable cause = exception.getCause();
        log.error("Party reference validation unavailable; returning HTTP 503: causeType={}, correlationId={}",
                cause == null ? "none" : cause.getClass().getSimpleName(),
                request.getAttribute(com.banking.platform.error.contract.CorrelationContext.REQUEST_ATTRIBUTE));
        return BankingProblems.response(HttpStatus.SERVICE_UNAVAILABLE, "PARTY.SERVICE_UNAVAILABLE",
                "Service Unavailable", "Party Service is unavailable.", request, true);
    }

    @ExceptionHandler(LedgerBalanceClient.LedgerBalanceUnavailableException.class)
    public ResponseEntity<ProblemDetail> ledgerUnavailable(
            LedgerBalanceClient.LedgerBalanceUnavailableException exception,
            HttpServletRequest request) {
        Throwable cause = exception.getCause();
        log.error("Ledger balance unavailable; returning HTTP 503: causeType={}, correlationId={}",
                cause == null ? "none" : cause.getClass().getSimpleName(),
                request.getAttribute(com.banking.platform.error.contract.CorrelationContext.REQUEST_ATTRIBUTE));
        return BankingProblems.response(HttpStatus.SERVICE_UNAVAILABLE, "LEDGER.SERVICE_UNAVAILABLE",
                "Service Unavailable", "Ledger Service is unavailable.", request, true);
    }

    @ExceptionHandler(AccountLifecycleService.AccountNonZeroBalanceException.class)
    public ResponseEntity<ProblemDetail> nonZeroBalance(
            AccountLifecycleService.AccountNonZeroBalanceException exception,
            HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.UNPROCESSABLE_ENTITY,
                "ACCOUNT.NON_ZERO_BALANCE",
                "Account cannot be closed",
                "Account balance must be zero before close approval.",
                request);
    }

    @ExceptionHandler(BranchReferenceClient.BranchServiceUnavailableException.class)
    public ResponseEntity<ProblemDetail> branchUnavailable(
            BranchReferenceClient.BranchServiceUnavailableException exception,
            HttpServletRequest request) {
        Throwable cause = exception.getCause();
        log.error("Branch reference validation unavailable; returning HTTP 503: causeType={}, correlationId={}",
                cause == null ? "none" : cause.getClass().getSimpleName(),
                request.getAttribute(com.banking.platform.error.contract.CorrelationContext.REQUEST_ATTRIBUTE));
        return BankingProblems.response(HttpStatus.SERVICE_UNAVAILABLE, "BRANCH.SERVICE_UNAVAILABLE",
                "Service Unavailable", "Branch Service is unavailable.", request, true);
    }

    @ExceptionHandler(AccountOpeningService.AccountOpeningRequestNotFoundException.class)
    public ResponseEntity<ProblemDetail> openingRequestNotFound(
            AccountOpeningService.AccountOpeningRequestNotFoundException exception,
            HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.NOT_FOUND, "ACCOUNT_OPENING.REQUEST_NOT_FOUND",
                "Account opening request not found",
                "The requested account opening request does not exist.", request);
    }

    @ExceptionHandler(AccountOpeningService.InvalidAccountOpeningStateException.class)
    public ResponseEntity<ProblemDetail> invalidOpeningState(
            AccountOpeningService.InvalidAccountOpeningStateException exception,
            HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "ACCOUNT_OPENING.INVALID_STATE",
                "Invalid account opening state",
                "Account opening request is not pending approval.", request);
    }

    @ExceptionHandler(AccountOpeningService.PendingAccountNumberExistsException.class)
    public ResponseEntity<ProblemDetail> pendingNumberExists(
            AccountOpeningService.PendingAccountNumberExistsException exception,
            HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "ACCOUNT_OPENING.PENDING_NUMBER_EXISTS",
                "Pending request exists",
                "A pending account opening request already exists for this account number.", request);
    }

    @ExceptionHandler(AccountOpeningService.RequestNotMakerException.class)
    public ResponseEntity<ProblemDetail> openingRequestNotMaker(
            AccountOpeningService.RequestNotMakerException exception,
            HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.FORBIDDEN, "ACCOUNT_OPENING.REQUEST_NOT_MAKER",
                "Forbidden", "Only the original maker can cancel a pending account opening request.", request);
    }

    @ExceptionHandler(AccountOpeningService.BranchNotEligibleException.class)
    public ResponseEntity<ProblemDetail> branchNotEligible(
            AccountOpeningService.BranchNotEligibleException exception,
            HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNT_OPENING.BRANCH_NOT_ELIGIBLE",
                "Branch not eligible",
                "The referenced branch must exist and be ACTIVE.", request);
    }

    @ExceptionHandler(AccountOpeningAuthorizationService.MakerCheckerViolationException.class)
    public ResponseEntity<ProblemDetail> makerCheckerViolation(
            AccountOpeningAuthorizationService.MakerCheckerViolationException exception,
            HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.FORBIDDEN, "ACCOUNT_OPENING.MAKER_CHECKER_VIOLATION",
                "Maker-checker violation",
                "Approver must be different from the request initiator.", request);
    }

    @ExceptionHandler(AccountLifecycleService.AccountLifecycleRequestNotFoundException.class)
    public ResponseEntity<ProblemDetail> lifecycleRequestNotFound(
            AccountLifecycleService.AccountLifecycleRequestNotFoundException exception,
            HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.NOT_FOUND, "ACCOUNT_LIFECYCLE.REQUEST_NOT_FOUND",
                "Account lifecycle request not found",
                "The requested account lifecycle request does not exist.", request);
    }

    @ExceptionHandler(AccountLifecycleService.InvalidAccountLifecycleStateException.class)
    public ResponseEntity<ProblemDetail> invalidLifecycleState(
            AccountLifecycleService.InvalidAccountLifecycleStateException exception,
            HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "ACCOUNT_LIFECYCLE.INVALID_STATE",
                "Invalid account lifecycle state",
                "Account lifecycle request is not pending approval.", request);
    }

    @ExceptionHandler(AccountLifecycleService.PendingLifecycleRequestExistsException.class)
    public ResponseEntity<ProblemDetail> pendingLifecycleExists(
            AccountLifecycleService.PendingLifecycleRequestExistsException exception,
            HttpServletRequest request) {
        return BankingProblems.response(HttpStatus.CONFLICT, "ACCOUNT_LIFECYCLE.PENDING_REQUEST_EXISTS",
                "Pending lifecycle request exists",
                "A pending lifecycle request already exists for this account.", request);
    }
}
