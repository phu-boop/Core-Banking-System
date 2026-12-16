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

    public void requireCreate(Jwt jwt) {
        if (!hasGlobalPermission(jwt, "account:create")) {
            throw new AccessDeniedException("Account create permission is required");
        }
    }

    public void requireRetailSeedCreate(Jwt jwt) {
        if (!hasClientRole(jwt, "account-service", "account-retail-seed-create")) {
            throw new AccessDeniedException("Retail seed account creation authority is required");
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
        if (!hasGlobalPermission(jwt, "account:manage")
                && !hasScopedPermission(jwt, "account:manage", account.accountId())
                && !hasScopedPartyPermission(jwt, account.partyId())) {
            throw new AccessDeniedException("Account manage permission is required");
        }
    }

    private boolean hasGlobalPermission(Jwt jwt, String permission) {
        Object claim = jwt.getClaims().get("account_permissions");
        return claim instanceof Collection<?> values
                && values.stream().anyMatch(permission::equals);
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

    private boolean hasScopedPermission(Jwt jwt, String permission, UUID accountId) {
        Object claim = jwt.getClaims().get("account_grants");
        if (!(claim instanceof Collection<?> grants)) {
            return false;
        }
        return grants.stream().anyMatch(value -> value instanceof Map<?, ?> grant
                && permission.equals(grant.get("permission"))
                && "ACCOUNT".equals(grant.get("scopeType"))
                && accountId.toString().equals(grant.get("scopeId")));
    }

    private boolean hasScopedPartyPermission(Jwt jwt, UUID partyId) {
        Object claim = jwt.getClaims().get("party_grants");
        if (!(claim instanceof Collection<?> grants)) {
            return false;
        }
        return grants.stream().anyMatch(value -> value instanceof Map<?, ?> grant
                && "party:self".equals(grant.get("permission"))
                && "PARTY".equals(grant.get("scopeType"))
                && partyId.toString().equals(grant.get("scopeId")));
    }
}
