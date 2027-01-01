package com.banking.platform.audit.application;

import com.banking.platform.audit.config.AuditSecurityProperties;
import java.util.Collection;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class AuditAuthorizationService {
    private static final String DEFAULT_CLIENT_ID = "audit-service";
    private final String clientId;

    public AuditAuthorizationService() {
        this.clientId = DEFAULT_CLIENT_ID;
    }

    @Autowired
    public AuditAuthorizationService(AuditSecurityProperties properties) {
        this.clientId = properties != null && properties.audience() != null
                && !properties.audience().isBlank()
                ? properties.audience()
                : DEFAULT_CLIENT_ID;
    }

    public void requireWrite(Jwt jwt) {
        if (!hasPermission(jwt, "audit:write")) {
            throw new AccessDeniedException("Audit write permission is required");
        }
    }

    public void requireRead(Jwt jwt) {
        if (!hasPermission(jwt, "audit:read")) {
            throw new AccessDeniedException("Audit read permission is required");
        }
    }

    private boolean hasPermission(Jwt jwt, String permission) {
        Object claim = jwt.getClaims().get("audit_permissions");
        if (claim instanceof Collection<?> values
                && values.stream().anyMatch(permission::equals)) {
            return true;
        }
        if (hasClientRole(jwt, permission)) {
            return true;
        }
        Object grants = jwt.getClaims().get("audit_grants");
        if (!(grants instanceof Collection<?> entries)) {
            return false;
        }
        return entries.stream()
                .filter(Map.class::isInstance)
                .map(value -> (Map<?, ?>) value)
                .anyMatch(grant -> permission.equals(grant.get("permission")));
    }

    private boolean hasClientRole(Jwt jwt, String role) {
        Object resourceAccess = jwt.getClaims().get("resource_access");
        if (!(resourceAccess instanceof Map<?, ?> resources)
                || !(resources.get(clientId) instanceof Map<?, ?> client)
                || !(client.get("roles") instanceof Collection<?> roles)) {
            return false;
        }
        return roles.stream().anyMatch(role::equals);
    }
}
