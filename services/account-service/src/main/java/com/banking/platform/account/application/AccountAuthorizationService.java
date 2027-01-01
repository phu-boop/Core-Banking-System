package com.banking.platform.account.application;

import com.banking.platform.account.domain.AccountResponse;
import com.banking.platform.account.integration.IdentityPrincipal;
import com.banking.platform.account.integration.IdentityPrincipalClient;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class AccountAuthorizationService {
    private final IdentityPrincipalClient identityPrincipalClient;

    public AccountAuthorizationService(IdentityPrincipalClient identityPrincipalClient) {
        this.identityPrincipalClient = identityPrincipalClient;
    }

    public void requireCreate(Jwt jwt, UUID requestedPartyId) {
        IdentityPrincipal principal = identityPrincipalClient.currentPrincipal(jwt.getTokenValue());
        UUID partyId = principal.partyId();
        if (partyId == null || !partyId.equals(requestedPartyId)
                || !hasGrant(principal, "account:create", "SELF", partyId)) {
            throw new AccessDeniedException("Account create permission is required");
        }
    }

    public void requireRetailSeedCreate(Jwt jwt) {
        if (!hasClientRole(jwt, "account-service", "account-retail-seed-create")) {
            throw new AccessDeniedException("Retail seed account creation authority is required");
        }
    }

    public void requireStaffEligibilityRead(Jwt jwt) {
        if (!hasClientRole(jwt, "account-service", "account-eligibility-reader")) {
            throw new AccessDeniedException("Staff account eligibility read authority is required");
        }
    }

    public void requireRead(Jwt jwt, AccountResponse account) {
        UUID partyId = requireSelfReadPartyId(jwt);
        if (!partyId.equals(account.partyId())) {
            throw new AccessDeniedException("Account read permission is required");
        }
    }

    public UUID requireList(Jwt jwt) {
        return requireSelfReadPartyId(jwt);
    }

    private UUID requireSelfReadPartyId(Jwt jwt) {
        IdentityPrincipal principal = identityPrincipalClient.currentPrincipal(jwt.getTokenValue());
        UUID partyId = principal.partyId();
        boolean hasSelfReadGrant = partyId != null
                && principal.grants().stream().anyMatch(grant ->
                        "account:read".equals(grant.permission())
                                && "SELF".equals(grant.scopeType())
                                && partyId.toString().equals(grant.scopeId()));
        if (!hasSelfReadGrant) {
            throw new AccessDeniedException("Account read permission is required");
        }
        return partyId;
    }

    public void requireManage(Jwt jwt, AccountResponse account) {
        IdentityPrincipal principal = identityPrincipalClient.currentPrincipal(jwt.getTokenValue());
        if (!hasGrant(principal, "account:manage", "ACCOUNT", account.accountId())) {
            throw new AccessDeniedException("Account manage permission is required");
        }
    }

    private boolean hasGrant(IdentityPrincipal principal, String permission,
                             String scopeType, UUID scopeId) {
        return principal.grants().stream().anyMatch(grant ->
                permission.equals(grant.permission())
                        && scopeType.equals(grant.scopeType())
                        && scopeId.toString().equals(grant.scopeId()));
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

}
