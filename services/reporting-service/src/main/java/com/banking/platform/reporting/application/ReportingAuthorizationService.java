package com.banking.platform.reporting.application;

import com.banking.platform.reporting.config.ReportingSecurityProperties;
import java.util.Collection;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class ReportingAuthorizationService {
    private static final String DEFAULT_CLIENT_ID = "reporting-service";
    private final String clientId;

    public ReportingAuthorizationService() {
        this.clientId = DEFAULT_CLIENT_ID;
    }

    @Autowired
    public ReportingAuthorizationService(ReportingSecurityProperties properties) {
        this.clientId = properties != null && properties.audience() != null
                && !properties.audience().isBlank()
                ? properties.audience()
                : DEFAULT_CLIENT_ID;
    }

    public void requireRead(Jwt jwt, String reportType) {
        if (!hasPermission(jwt, "report:" + reportType.toLowerCase() + ":read")) {
            throw new AccessDeniedException("Reporting read permission is required");
        }
    }

    public void requireScope(Jwt jwt, String organizationId, String accountId, String branchId) {
        if (organizationId != null && !organizationId.isBlank()
                && !hasScope(jwt, "organizations", organizationId)) {
            throw new AccessDeniedException("Organization scope is denied");
        }
        if (accountId != null && !accountId.isBlank()
                && !hasScope(jwt, "accounts", accountId)) {
            throw new AccessDeniedException("Account scope is denied");
        }
        if (branchId != null && !branchId.isBlank()
                && !hasScope(jwt, "branches", branchId)) {
            throw new AccessDeniedException("Branch scope is denied");
        }
    }

    private boolean hasPermission(Jwt jwt, String permission) {
        Object claim = jwt.getClaims().get("report_permissions");
        if (claim instanceof Collection<?> values
                && values.stream().anyMatch(permission::equals)) {
            return true;
        }
        return hasClientRole(jwt, permission);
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

    private boolean hasScope(Jwt jwt, String claimName, String value) {
        Object claim = jwt.getClaims().get(claimName);
        return claim instanceof Collection<?> values
                && values.stream().anyMatch(value::equals);
    }
}
