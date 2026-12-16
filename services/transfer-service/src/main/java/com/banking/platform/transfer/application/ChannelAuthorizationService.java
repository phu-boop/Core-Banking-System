package com.banking.platform.transfer.application;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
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
        IdentityPrincipalClient.IdentityPrincipal principal =
                identityPrincipalClient.get(jwt.getTokenValue());
        if (principal == null || principal.partyId() == null) {
            missingPermissions.add("active identity principal");
        }
        if (!hasSelfTransferSubmitGrant(principal)) {
            missingPermissions.add("transfer:submit (SELF scope)");
        }
        boolean sourceAccountAllowed = hasAccountPermission(jwt, principal, sourceAccountId);
        boolean destinationAccountAllowed = hasAccountPermission(jwt, principal, destinationAccountId);
        boolean processingBranchAllowed = hasBranchPermission(jwt, principal, processingBranchId);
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

    private boolean hasSelfTransferSubmitGrant(
            IdentityPrincipalClient.IdentityPrincipal principal) {
        return principal != null && principal.partyId() != null
                && principal.grants() != null
                && principal.grants().stream().anyMatch(grant ->
                        "transfer:submit".equals(grant.permission())
                                && "SELF".equals(grant.scopeType())
                                && principal.partyId().toString().equals(grant.scopeId()));
    }

    public void requireTransferRead(Jwt jwt, UUID transferId, boolean submittedByCaller) {
        if (!submittedByCaller
                && !hasGlobalPermission(jwt, "transfer:read")
                && !hasScopedPermission(jwt, "transfer:read", transferId)) {
            throw new AccessDeniedException("Transfer read permission is required");
        }
    }

    private boolean hasAccountPermission(
            Jwt jwt, IdentityPrincipalClient.IdentityPrincipal principal, UUID accountId) {
        return hasGlobalPermission(jwt, "account:manage")
                || hasGlobalPermission(jwt, "account:read")
                || hasScopedIdentityGrant(
                        principal, "account:read", "account:manage", "ACCOUNT", accountId);
    }

    private boolean hasBranchPermission(
            Jwt jwt, IdentityPrincipalClient.IdentityPrincipal principal, UUID branchId) {
        return hasGlobalPermission(jwt, "branch:read")
                || hasGlobalPermission(jwt, "branch:manage")
                || hasScopedIdentityGrant(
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
                        (readPermission.equals(grant.permission())
                                || managePermission.equals(grant.permission()))
                                && scopeType.equals(grant.scopeType())
                                && resourceId.toString().equals(grant.scopeId()));
    }

    private boolean hasGlobalPermission(Jwt jwt, String permission) {
        String claimName = permission.substring(0, permission.indexOf(':')) + "_permissions";
        Object claim = jwt.getClaims().get(claimName);
        return claim instanceof Collection<?> values
                && values.stream().anyMatch(permission::equals);
    }

    private boolean hasScopedPermission(Jwt jwt, String permission, UUID resourceId) {
        Object claim = jwt.getClaims().get("transfer_grants");
        if (!(claim instanceof Collection<?> grants)) {
            return false;
        }
        return grants.stream().anyMatch(value -> value instanceof Map<?, ?> grant
                && permission.equals(grant.get("permission"))
                && "TRANSFER".equals(grant.get("scopeType"))
                && resourceId.toString().equals(grant.get("scopeId")));
    }
}
