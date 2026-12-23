package com.banking.platform.branch.application;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.banking.platform.branch.integration.IdentityGrant;
import com.banking.platform.branch.integration.IdentityPrincipal;
import com.banking.platform.branch.integration.IdentityPrincipalClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class BranchAuthorizationService {
    private static final String BRANCH_SERVICE_CLIENT = "branch-service";
    private static final String CATALOG_ADMIN_ROLE = "branch-catalog-admin";
    private final IdentityPrincipalClient identityPrincipalClient;

    public BranchAuthorizationService(IdentityPrincipalClient identityPrincipalClient) {
        this.identityPrincipalClient = identityPrincipalClient;
    }

    public void requireAdministration(Jwt jwt) {
        if (!hasClientRole(jwt, BRANCH_SERVICE_CLIENT, CATALOG_ADMIN_ROLE)) {
            throw new AccessDeniedException("Branch administration permission is required");
        }
    }

    public List<UUID> requireListVisibility(Jwt jwt) {
        List<UUID> branchIds = scopedBranchIds(jwt);
        if (branchIds.isEmpty()) {
            throw new AccessDeniedException("Branch read permission is required");
        }
        return branchIds;
    }

    public boolean canRead(Jwt jwt, UUID branchId) {
        return scopedBranchIds(jwt).contains(branchId);
    }

    private boolean hasClientRole(Jwt jwt, String clientId, String role) {
        Object resourceAccess = jwt.getClaims().get("resource_access");
        if (!(resourceAccess instanceof Map<?, ?> resources)
                || !(resources.get(clientId) instanceof Map<?, ?> client)
                || !(client.get("roles") instanceof Collection<?> roles)) {
            return false;
        }
        return roles.stream().anyMatch(role::equals);
    }

    private List<UUID> scopedBranchIds(Jwt jwt) {
        IdentityPrincipal principal = identityPrincipalClient.currentPrincipal(jwt.getTokenValue());
        Set<UUID> branchIds = new LinkedHashSet<>();
        for (IdentityGrant grant : principal.grants()) {
            if (grant == null || !"branch:read".equals(grant.permission())
                    || !"BRANCH".equals(grant.scopeType()) || grant.scopeId() == null) {
                continue;
            }
            try {
                branchIds.add(UUID.fromString(grant.scopeId()));
            } catch (IllegalArgumentException ignored) {
                // Invalid Identity scope data is not treated as an authorization grant.
            }
        }
        return List.copyOf(branchIds);
    }
}
