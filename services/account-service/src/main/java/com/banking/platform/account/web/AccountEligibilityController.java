package com.banking.platform.account.web;

import com.banking.platform.account.application.AccountService;
import com.banking.platform.account.application.AccountAuthorizationService;
import com.banking.platform.account.domain.AccountEligibilityResponse;
import com.banking.platform.account.domain.AccountResponse;
import com.banking.platform.account.domain.AccountStatus;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1/accounts")
public class AccountEligibilityController {
    private final AccountService service;
    private final AccountAuthorizationService authorization;

    public AccountEligibilityController(
            AccountService service,
            AccountAuthorizationService authorization) {
        this.service = service;
        this.authorization = authorization;
    }

    @GetMapping("/{accountId}/eligibility")
    public AccountEligibilityResponse eligibility(
            @PathVariable UUID accountId,
            @AuthenticationPrincipal Jwt jwt) {
        authorization.requireRead(jwt, service.get(accountId));
        return service.eligibility(accountId);
    }

    @GetMapping("/{accountId}/staff-eligibility")
    public StaffAccountEligibilityResponse staffEligibility(
            @PathVariable UUID accountId,
            @AuthenticationPrincipal Jwt jwt) {
        authorization.requireStaffEligibilityRead(jwt);
        AccountResponse account = service.get(accountId);
        return new StaffAccountEligibilityResponse(
                account.accountId(),
                maskAccountNumber(account.accountNumber()),
                account.currency(),
                account.status(),
                account.status() == AccountStatus.ACTIVE);
    }

    @GetMapping("/{accountId}/recipient-summary")
    public RecipientSummaryResponse recipientSummary(
            @PathVariable UUID accountId,
            @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new org.springframework.security.access.AccessDeniedException("Authenticated caller required");
        }
        AccountResponse account = service.get(accountId);
        return new RecipientSummaryResponse(
                account.accountId(),
                maskAccountNumber(account.accountNumber()),
                account.accountType(),
                account.currency(),
                account.status(),
                account.status() == AccountStatus.ACTIVE && "VND".equals(account.currency()));
    }

    private static String maskAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.length() <= 4) return "****";
        return "****" + accountNumber.substring(accountNumber.length() - 4);
    }

    public record StaffAccountEligibilityResponse(
            UUID accountId,
            String maskedAccountNumber,
            String currency,
            AccountStatus status,
            boolean eligible) {
    }

    public record RecipientSummaryResponse(
            UUID accountId,
            String maskedAccountNumber,
            String accountType,
            String currency,
            AccountStatus status,
            boolean eligible) {
    }
}
