package com.banking.platform.account.web;

import com.banking.platform.account.application.AccountService;
import com.banking.platform.account.application.port.out.AccountRepository;
import com.banking.platform.account.domain.AccountStatus;
import com.banking.platform.account.domain.StaffAccountListResponse;
import com.banking.platform.account.domain.StaffAccountSummaryResponse;
import com.banking.platform.account.integration.IdentityPrincipal;
import com.banking.platform.account.integration.IdentityPrincipalClient;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/staff/accounts")
public class AccountStaffLookupController {
    private static final Set<String> ALLOWED_BRANCH_PERMISSIONS = Set.of(
            "account-opening:read",
            "account-opening:request",
            "account-opening:approve",
            "account-lifecycle:read",
            "account-lifecycle:request",
            "account-lifecycle:approve");

    private final AccountRepository accountRepository;
    private final IdentityPrincipalClient identityPrincipalClient;

    public AccountStaffLookupController(
            AccountRepository accountRepository,
            IdentityPrincipalClient identityPrincipalClient) {
        this.accountRepository = accountRepository;
        this.identityPrincipalClient = identityPrincipalClient;
    }

    @GetMapping
    public StaffAccountListResponse lookup(
            @RequestParam UUID branchId,
            @RequestParam(required = false) UUID partyId,
            @RequestParam(required = false) AccountStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        if (branchId == null) {
            throw new AccountService.InvalidAccountException("branchId is required");
        }
        if (page < 0 || page > 10_000) {
            throw new AccountService.InvalidAccountException("page must be between 0 and 10000");
        }
        if (size < 1 || size > 100) {
            throw new AccountService.InvalidAccountException("size must be between 1 and 100");
        }
        if (q != null && q.trim().length() > 64) {
            throw new AccountService.InvalidAccountException("q must be at most 64 characters");
        }

        IdentityPrincipal principal = identityPrincipalClient.currentPrincipal(jwt.getTokenValue());
        requireBranchAccess(principal, branchId);

        String normalizedQuery = q == null || q.isBlank() ? null : q.trim();
        int offset = page * size;
        List<StaffAccountSummaryResponse> items = accountRepository
                .searchForStaff(branchId, partyId, status, normalizedQuery, offset, size)
                .stream()
                .map(row -> new StaffAccountSummaryResponse(
                        row.accountId(),
                        maskAccountNumber(row.accountNumber()),
                        row.partyId(),
                        row.accountType(),
                        row.status(),
                        row.currency(),
                        row.branchId(),
                        row.createdAt(),
                        row.updatedAt()))
                .toList();
        long total = accountRepository.countForStaff(branchId, partyId, status, normalizedQuery);
        return new StaffAccountListResponse(branchId, items, page, size, total);
    }

    private void requireBranchAccess(IdentityPrincipal principal, UUID branchId) {
        String target = branchId.toString();
        boolean allowed = principal != null
                && principal.grants() != null
                && principal.grants().stream().anyMatch(grant ->
                        grant != null
                                && "BRANCH".equals(grant.scopeType())
                                && target.equals(grant.scopeId())
                                && ALLOWED_BRANCH_PERMISSIONS.contains(grant.permission()));
        if (!allowed) {
            throw new AccessDeniedException(
                    "Branch-scoped account read/opening/lifecycle grant is required");
        }
    }

    private static String maskAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.length() <= 4) {
            return "****";
        }
        return "****" + accountNumber.substring(accountNumber.length() - 4);
    }
}
