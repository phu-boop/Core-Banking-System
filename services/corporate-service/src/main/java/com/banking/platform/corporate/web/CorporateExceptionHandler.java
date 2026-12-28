package com.banking.platform.corporate.web;

import com.banking.platform.corporate.application.ApprovalPolicyService.ApprovalPolicyConflictException;
import com.banking.platform.corporate.application.ApprovalPolicyService.ApprovalPolicyNotFoundException;
import com.banking.platform.corporate.application.ApprovalPolicyService.InvalidApprovalPolicyException;
import com.banking.platform.corporate.application.ApprovalRequestConflictException;
import com.banking.platform.corporate.application.ApprovalRequestNotFoundException;
import com.banking.platform.corporate.application.ApprovalRequestValidationException;
import com.banking.platform.corporate.application.IneligibleApproverException;
import com.banking.platform.corporate.application.MakerCheckerException;
import com.banking.platform.corporate.application.MembershipService.MembershipNotFoundException;
import com.banking.platform.corporate.application.MembershipService.MembershipValidationException;
import com.banking.platform.corporate.application.OrganizationService.DuplicateOrganizationPartyException;
import com.banking.platform.corporate.application.OrganizationService.InvalidOrganizationException;
import com.banking.platform.corporate.application.OrganizationService.OrganizationNotFoundException;
import com.banking.platform.corporate.integration.OidcIdentityPrincipalClient.IdentityServiceUnavailableException;
import com.banking.platform.corporate.integration.OidcPartyReferenceClient.PartyServiceUnavailableException;
import com.banking.platform.error.contract.BankingProblems;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class CorporateExceptionHandler {
    @ExceptionHandler(InvalidOrganizationException.class)
    public ResponseEntity<ProblemDetail> invalid(InvalidOrganizationException exception,
                                                 HttpServletRequest request) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, "CORPORATE.INVALID_ORGANIZATION",
                "Invalid organization", exception.getMessage(), request);
    }

    @ExceptionHandler(DuplicateOrganizationPartyException.class)
    public ResponseEntity<ProblemDetail> duplicate(DuplicateOrganizationPartyException exception,
                                                   HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "CORPORATE.ORGANIZATION_PARTY_ALREADY_LINKED",
                "Organization already linked", "This party is already linked to an organization.", request);
    }

    @ExceptionHandler(OrganizationNotFoundException.class)
    public ResponseEntity<ProblemDetail> notFound(OrganizationNotFoundException exception,
                                                  HttpServletRequest request) {
        return error(HttpStatus.NOT_FOUND, "CORPORATE.ORGANIZATION_NOT_FOUND",
                "Organization not found", "The requested organization does not exist.", request);
    }

    @ExceptionHandler(PartyServiceUnavailableException.class)
    public ResponseEntity<ProblemDetail> partyUnavailable(PartyServiceUnavailableException exception,
                                                          HttpServletRequest request) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "PARTY.SERVICE_UNAVAILABLE",
                "Service Unavailable", "Party reference validation is temporarily unavailable.", request, true);
    }

    @ExceptionHandler(IdentityServiceUnavailableException.class)
    public ResponseEntity<ProblemDetail> identityUnavailable(IdentityServiceUnavailableException exception,
                                                             HttpServletRequest request) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "AUTH.IDENTITY_AUTHORIZATION_UNAVAILABLE",
                "Service Unavailable", "Identity authorization validation is temporarily unavailable.", request, true);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> accessDenied(AccessDeniedException exception,
                                                      HttpServletRequest request) {
        return error(HttpStatus.FORBIDDEN, "AUTH.ACCESS_DENIED",
                "Forbidden", "Access to this operation is denied.", request);
    }

    @ExceptionHandler(InvalidApprovalPolicyException.class)
    public ResponseEntity<ProblemDetail> invalidApprovalPolicy(
            InvalidApprovalPolicyException exception, HttpServletRequest request) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, "CORPORATE.INVALID_APPROVAL_POLICY",
                "Invalid approval policy", exception.getMessage(), request);
    }

    @ExceptionHandler(ApprovalPolicyConflictException.class)
    public ResponseEntity<ProblemDetail> approvalPolicyConflict(
            ApprovalPolicyConflictException exception, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "CORPORATE.APPROVAL_POLICY_CONFLICT",
                "Approval policy conflict", exception.getMessage(), request);
    }

    @ExceptionHandler(ApprovalPolicyNotFoundException.class)
    public ResponseEntity<ProblemDetail> approvalPolicyNotFound(
            ApprovalPolicyNotFoundException exception, HttpServletRequest request) {
        return error(HttpStatus.NOT_FOUND, "CORPORATE.APPROVAL_POLICY_NOT_FOUND",
                "Approval policy not found", "The requested approval policy does not exist.", request);
    }

    @ExceptionHandler(ApprovalRequestValidationException.class)
    public ResponseEntity<ProblemDetail> invalidApprovalRequest(
            ApprovalRequestValidationException exception, HttpServletRequest request) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, "CORPORATE.INVALID_APPROVAL_REQUEST",
                "Invalid approval request", exception.getMessage(), request);
    }

    @ExceptionHandler(ApprovalRequestConflictException.class)
    public ResponseEntity<ProblemDetail> approvalRequestConflict(
            ApprovalRequestConflictException exception, HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, "CORPORATE.APPROVAL_REQUEST_CONFLICT",
                "Approval request conflict", exception.getMessage(), request);
    }

    @ExceptionHandler(ApprovalRequestNotFoundException.class)
    public ResponseEntity<ProblemDetail> approvalRequestNotFound(
            ApprovalRequestNotFoundException exception, HttpServletRequest request) {
        return error(HttpStatus.NOT_FOUND, "CORPORATE.APPROVAL_REQUEST_NOT_FOUND",
                "Approval request not found", "The requested approval request does not exist.", request);
    }

    @ExceptionHandler(MakerCheckerException.class)
    public ResponseEntity<ProblemDetail> makerChecker(
            MakerCheckerException exception, HttpServletRequest request) {
        return error(HttpStatus.FORBIDDEN, "CORPORATE.MAKER_CHECKER_VIOLATION",
                "Maker-checker violation", exception.getMessage(), request);
    }

    @ExceptionHandler(IneligibleApproverException.class)
    public ResponseEntity<ProblemDetail> ineligibleApprover(
            IneligibleApproverException exception, HttpServletRequest request) {
        return error(HttpStatus.FORBIDDEN, "CORPORATE.APPROVER_NOT_ELIGIBLE",
                "Approver not eligible", exception.getMessage(), request);
    }

    @ExceptionHandler(MembershipValidationException.class)
    public ResponseEntity<ProblemDetail> invalidMembership(
            MembershipValidationException exception, HttpServletRequest request) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, "CORPORATE.INVALID_MEMBERSHIP",
                "Invalid membership", exception.getMessage(), request);
    }

    @ExceptionHandler(MembershipNotFoundException.class)
    public ResponseEntity<ProblemDetail> membershipNotFound(
            MembershipNotFoundException exception, HttpServletRequest request) {
        return error(HttpStatus.NOT_FOUND, "CORPORATE.MEMBERSHIP_NOT_FOUND",
                "Membership not found", "The requested membership does not exist.", request);
    }

    private ResponseEntity<ProblemDetail> error(HttpStatus status, String code,
                                                String title, String detail,
                                                HttpServletRequest request) {
        return BankingProblems.response(status, code, title, detail, request);
    }

    private ResponseEntity<ProblemDetail> error(HttpStatus status, String code,
                                                String title, String detail,
                                                HttpServletRequest request, boolean retryable) {
        return BankingProblems.response(status, code, title, detail, request, retryable);
    }
}
