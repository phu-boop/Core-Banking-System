package com.banking.platform.transfer.application;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import com.banking.platform.transfer.integration.IdentityPrincipalClient;
import org.springframework.beans.factory.annotation.Autowired;

@Component
public class ChannelAuthorizationService {
    private static final Logger logger =
            LoggerFactory.getLogger(ChannelAuthorizationService.class);
    private final IdentityPrincipalClient identityPrincipalClient;

    @Autowired
    public ChannelAuthorizationService(IdentityPrincipalClient identityPrincipalClient) {
        this.identityPrincipalClient = identityPrincipalClient;
    }

    public void requireRetailSubmit(Jwt jwt, UUID processingBranchId,
                                    UUID sourceAccountId, UUID destinationAccountId) {
        List<String> missingPermissions = new ArrayList<>();
        IdentityPrincipalClient.IdentityPrincipal principal = activePrincipal(jwt);
        if (principal == null || principal.partyId() == null) {
            missingPermissions.add("active identity principal");
        }
        if (!hasSelfTransferSubmitGrant(principal)) {
            missingPermissions.add("transfer:submit (SELF scope)");
        }
        boolean sourceAccountAllowed = hasAccountPermission(principal, sourceAccountId);
        boolean destinationAccountAllowed = hasAccountPermission(principal, destinationAccountId);
        boolean processingBranchAllowed = hasBranchPermission(principal, processingBranchId);
        if (!sourceAccountAllowed) {
            missingPermissions.add("account:read or account:manage (source, ACCOUNT scope)");
        }
        if (!destinationAccountAllowed) {
            missingPermissions.add("account:read or account:manage (destination, ACCOUNT scope)");
        }
        if (!processingBranchAllowed) {
            missingPermissions.add("branch:read or branch:manage (processing branch, BRANCH scope)");
        }
        if (!missingPermissions.isEmpty()) {
            logger.warn(
                    "Retail transfer authorization denied; missingPermissions={}, "
                            + "accountRead(source={}, destination={}), processingBranchRead={}",
                    missingPermissions, sourceAccountAllowed, destinationAccountAllowed,
                    processingBranchAllowed);
            throw new AccessDeniedException("Required retail transfer permissions are missing");
        }
    }

    public void requireRetailTransferRead(Jwt jwt, boolean submittedByCaller) {
        activePrincipal(jwt);
        if (!submittedByCaller) {
            throw new AccessDeniedException("Transfer read permission is required");
        }
    }

    public void requireP2pSubmit(Jwt jwt, UUID processingBranchId, UUID sourceAccountId) {
        List<String> missingPermissions = new ArrayList<>();
        IdentityPrincipalClient.IdentityPrincipal principal = activePrincipal(jwt);
        if (principal == null || principal.partyId() == null) {
            missingPermissions.add("active identity principal");
        }
        if (!hasSelfTransferSubmitGrant(principal)) {
            missingPermissions.add("transfer:submit (SELF scope)");
        }
        if (!hasAccountPermission(principal, sourceAccountId)) {
            missingPermissions.add("account:read or account:manage (source, ACCOUNT scope)");
        }
        if (!hasBranchPermission(principal, processingBranchId)) {
            missingPermissions.add("branch:read or branch:manage (processing branch, BRANCH scope)");
        }
        if (!missingPermissions.isEmpty()) {
            logger.warn("P2P transfer authorization denied; missingPermissions={}", missingPermissions);
            throw new AccessDeniedException("Required P2P transfer permissions are missing");
        }
    }

    public void requireActivePrincipal(Jwt jwt) {
        activePrincipal(jwt);
    }

    public void requirePolicyAdmin(Jwt jwt) {
        IdentityPrincipalClient.IdentityPrincipal principal = activePrincipal(jwt);
        boolean allowed = principal.grants().stream().anyMatch(grant ->
                grant != null && (
                        "transfer-policy:manage".equals(grant.permission())
                                || "system:admin".equals(grant.permission())));
        if (!allowed) {
            throw new AccessDeniedException("Transfer policy management permission is required");
        }
    }

    public void requireTransferRead(Jwt jwt, UUID organizationId, boolean submittedByCaller) {
        IdentityPrincipalClient.IdentityPrincipal principal = activePrincipal(jwt);
        if (!submittedByCaller
                && !hasScopedIdentityGrant(
                        principal, "transfer:read", "ORGANIZATION", organizationId)) {
            throw new AccessDeniedException("Transfer read permission is required");
        }
    }

    public void requireOrganizationList(Jwt jwt, UUID organizationId) {
        IdentityPrincipalClient.IdentityPrincipal principal = activePrincipal(jwt);
        boolean allowed = hasScopedIdentityGrant(principal, "transfer:read", "ORGANIZATION", organizationId)
                || hasScopedIdentityGrant(principal, "transfer:submit", "ORGANIZATION", organizationId)
                || hasScopedIdentityGrant(principal, "approval-request:submit", "ORGANIZATION", organizationId);
        if (!allowed) {
            throw new AccessDeniedException("Organization transfer read/submit permission is required");
        }
    }

    public void requireTransferExecution(Jwt jwt, UUID organizationId) {
        IdentityPrincipalClient.IdentityPrincipal principal = activePrincipal(jwt);
        if (!hasScopedIdentityGrant(
                principal, "transfer:execute", "ORGANIZATION", organizationId)) {
            throw new AccessDeniedException("Transfer execution permission is required");
        }
    }

    public void requireCorporateSubmit(Jwt jwt, UUID organizationId) {
        IdentityPrincipalClient.IdentityPrincipal principal = activePrincipal(jwt);
        if (!hasScopedIdentityGrant(
                principal, "transfer:submit", "ORGANIZATION", organizationId)
                && !hasScopedIdentityGrant(
                        principal, "approval-request:submit", "ORGANIZATION", organizationId)) {
            throw new AccessDeniedException(
                    "Organization-scoped corporate transfer submission permission is required");
        }
    }

    public void requireApprovalRefresh(Jwt jwt, UUID organizationId) {
        requireRefreshPermission(
                jwt, organizationId, "transfer:approval:refresh");
    }

    public void requirePaymentRefresh(Jwt jwt, UUID organizationId) {
        requireRefreshPermission(jwt, organizationId, "payment:reconcile");
    }

    private void requireRefreshPermission(Jwt jwt, UUID organizationId, String permission) {
        IdentityPrincipalClient.IdentityPrincipal principal = activePrincipal(jwt);
        if (!hasScopedIdentityGrant(principal, permission, "ORGANIZATION", organizationId)) {
            throw new AccessDeniedException("Transfer refresh permission is required");
        }
    }

    private IdentityPrincipalClient.IdentityPrincipal activePrincipal(Jwt jwt) {
        IdentityPrincipalClient.IdentityPrincipal principal =
                identityPrincipalClient.get(jwt.getTokenValue());
        if (principal == null || principal.userId() == null || principal.grants() == null) {
            throw new AccessDeniedException("Active Identity principal is required");
        }
        return principal;
    }

    private boolean hasSelfTransferSubmitGrant(
            IdentityPrincipalClient.IdentityPrincipal principal) {
        return principal != null && principal.partyId() != null
                && principal.grants() != null
                && principal.grants().stream().anyMatch(grant ->
                        "transfer:submit".equals(grant.permission())
                                && "SELF".equals(grant.scopeType())
                                && principal.partyId().toString().equals(grant.scopeId()));
    }

    private boolean hasAccountPermission(
            IdentityPrincipalClient.IdentityPrincipal principal, UUID accountId) {
        return hasScopedIdentityGrant(
                principal, "account:read", "account:manage", "ACCOUNT", accountId);
    }

    private boolean hasBranchPermission(
            IdentityPrincipalClient.IdentityPrincipal principal, UUID branchId) {
        return hasScopedIdentityGrant(
                principal, "branch:read", "branch:manage", "BRANCH", branchId);
    }

    private boolean hasScopedIdentityGrant(
            IdentityPrincipalClient.IdentityPrincipal principal,
            String readPermission,
            String managePermission,
            String scopeType,
            UUID resourceId) {
        return principal != null
                && principal.grants() != null
                && principal.grants().stream().anyMatch(grant ->
                        grant != null
                                && (readPermission.equals(grant.permission())
                                || managePermission.equals(grant.permission()))
                                && scopeType.equals(grant.scopeType())
                                && resourceId.toString().equals(grant.scopeId()));
    }

    private boolean hasScopedIdentityGrant(
            IdentityPrincipalClient.IdentityPrincipal principal,
            String permission,
            String scopeType,
            UUID resourceId) {
        return principal != null
                && principal.grants() != null
                && principal.grants().stream().anyMatch(grant ->
                        grant != null
                                && permission.equals(grant.permission())
                                && scopeType.equals(grant.scopeType())
                                && resourceId.toString().equals(grant.scopeId()));
    }
}
