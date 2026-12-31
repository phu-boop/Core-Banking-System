package com.banking.platform.account.application;

import com.banking.platform.account.integration.IdentityPrincipal;
import com.banking.platform.account.integration.IdentityPrincipalClient;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class AccountLifecycleAuthorizationService {
    public static final String PERMISSION_REQUEST = "account-lifecycle:request";
    public static final String PERMISSION_READ = "account-lifecycle:read";
    public static final String PERMISSION_APPROVE = "account-lifecycle:approve";
    private static final String SCOPE_BRANCH = "BRANCH";

    private final IdentityPrincipalClient identityPrincipalClient;

    public AccountLifecycleAuthorizationService(IdentityPrincipalClient identityPrincipalClient) {
        this.identityPrincipalClient = identityPrincipalClient;
    }

    public IdentityPrincipal resolvePrincipal(Jwt jwt) {
        return identityPrincipalClient.currentPrincipal(jwt.getTokenValue());
    }

    public void requireRequest(IdentityPrincipal principal, UUID branchId) {
        if (branchId == null || !hasBranchGrant(principal, PERMISSION_REQUEST, branchId)) {
            throw new AccessDeniedException("account-lifecycle:request grant for branch is required");
        }
    }

    public void requireList(IdentityPrincipal principal, UUID branchId) {
        if (branchId == null || !hasBranchGrant(principal, PERMISSION_READ, branchId)) {
            throw new AccessDeniedException("account-lifecycle:read grant for branch is required");
        }
    }

    public boolean canRead(IdentityPrincipal principal, UUID branchId, UUID initiatorUserId) {
        if (branchId == null || principal == null) {
            return false;
        }
        if (hasBranchGrant(principal, PERMISSION_READ, branchId)
                || hasBranchGrant(principal, PERMISSION_REQUEST, branchId)
                || hasBranchGrant(principal, PERMISSION_APPROVE, branchId)) {
            return true;
        }
        return initiatorUserId != null && initiatorUserId.equals(principal.userId());
    }

    public void requireApprove(IdentityPrincipal principal, UUID branchId) {
        if (branchId == null || !hasBranchGrant(principal, PERMISSION_APPROVE, branchId)) {
            throw new AccessDeniedException("account-lifecycle:approve grant for branch is required");
        }
    }

    public void assertMakerChecker(
            IdentityPrincipal approver, String approverActor,
            UUID initiatorUserId, String initiatorActor) {
        if (approver.userId().equals(initiatorUserId)
                || (approverActor != null && approverActor.equals(initiatorActor))) {
            throw new AccountOpeningAuthorizationService.MakerCheckerViolationException();
        }
    }

    private boolean hasBranchGrant(IdentityPrincipal principal, String permission, UUID branchId) {
        if (principal == null || principal.grants() == null) {
            return false;
        }
        String target = branchId.toString();
        return principal.grants().stream().anyMatch(grant ->
                grant != null
                        && permission.equals(grant.permission())
                        && SCOPE_BRANCH.equals(grant.scopeType())
                        && target.equals(grant.scopeId()));
    }
}
