package com.banking.platform.branch.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.banking.platform.branch.integration.IdentityGrant;
import com.banking.platform.branch.integration.IdentityPrincipal;
import com.banking.platform.branch.integration.IdentityPrincipalClient;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

class BranchAuthorizationServiceTests {
    private final IdentityPrincipalClient identityClient = mock(IdentityPrincipalClient.class);
    private final BranchAuthorizationService service = new BranchAuthorizationService(identityClient);

    @Test
    void branchReadRequiresExactIdentityBranchGrant() {
        UUID branchId = UUID.randomUUID();
        when(identityClient.currentPrincipal("reader")).thenReturn(principal(
                new IdentityGrant("branch:read", "BRANCH", branchId.toString())));

        assertTrue(service.canRead(jwt("reader"), branchId));
        assertFalse(service.canRead(jwt("reader"), UUID.randomUUID()));
        assertEquals(List.of(branchId), service.requireListVisibility(jwt("reader")));
    }

    @Test
    void globalAndJwtBranchClaimsDoNotGrantReadVisibility() {
        UUID branchId = UUID.randomUUID();
        when(identityClient.currentPrincipal("legacy")).thenReturn(principal());
        Jwt legacyJwt = Jwt.withTokenValue("legacy")
                .header("alg", "none")
                .subject("legacy-user")
                .claim("branch_permissions", List.of("branch:read"))
                .claim("branch_grants", List.of(Map.of(
                        "permission", "branch:read",
                        "scopeType", "BRANCH",
                        "scopeId", branchId.toString())))
                .build();

        assertFalse(service.canRead(legacyJwt, branchId));
        assertThrows(AccessDeniedException.class,
                () -> service.requireListVisibility(legacyJwt));
    }

    @Test
    void createAdministrationRequiresBranchServiceClientRole() {
        Jwt clientRoleJwt = Jwt.withTokenValue("admin")
                .header("alg", "none")
                .subject("operator")
                .claim("resource_access", Map.of(
                        "branch-service",
                        Map.of("roles", List.of("branch-catalog-admin"))))
                .build();
        Jwt legacyJwt = Jwt.withTokenValue("legacy-admin")
                .header("alg", "none")
                .subject("operator")
                .claim("branch_permissions", List.of("branch:admin"))
                .build();

        service.requireAdministration(clientRoleJwt);
        assertThrows(AccessDeniedException.class,
                () -> service.requireAdministration(legacyJwt));
    }

    @Test
    void malformedIdentityScopeIsIgnored() {
        when(identityClient.currentPrincipal("reader")).thenReturn(principal(
                new IdentityGrant("branch:read", "BRANCH", "not-a-uuid")));

        assertThrows(AccessDeniedException.class,
                () -> service.requireListVisibility(jwt("reader")));
    }

    private IdentityPrincipal principal(IdentityGrant... grants) {
        return new IdentityPrincipal(UUID.randomUUID(), List.of(grants));
    }

    private Jwt jwt(String token) {
        return Jwt.withTokenValue(token)
                .header("alg", "none")
                .subject("reader")
                .build();
    }
}
