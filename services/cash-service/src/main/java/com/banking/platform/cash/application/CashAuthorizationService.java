package com.banking.platform.cash.application;

import com.banking.platform.cash.integration.IdentityPrincipalClient;
import com.banking.platform.cash.integration.IdentityPrincipalClient.IdentityPrincipal;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class CashAuthorizationService {
    private final IdentityPrincipalClient identityClient;

    public CashAuthorizationService(IdentityPrincipalClient identityClient) {
        this.identityClient = identityClient;
    }

    public IdentityPrincipal requireBranchPermission(Jwt jwt, String permission, UUID branchId) {
        if (branchId == null) {
            throw new AccessDeniedException("Branch scope is required");
        }
        IdentityPrincipal principal = identityClient.currentPrincipal(jwt.getTokenValue());
        boolean allowed = principal.grants().stream().anyMatch(grant ->
                grant != null
                        && permission.equals(grant.permission())
                        && "BRANCH".equals(grant.scopeType())
                        && branchId.toString().equals(grant.scopeId()));
        if (!allowed) {
            throw new AccessDeniedException("Missing branch permission: " + permission);
        }
        return principal;
    }

    public void assertMakerChecker(UUID makerUserId, UUID checkerUserId) {
        if (makerUserId != null && makerUserId.equals(checkerUserId)) {
            throw new CashExceptions.CashConflictException(
                    "CASH.MAKER_CHECKER_VIOLATION",
                    "Checker must be different from maker.");
        }
    }
}
