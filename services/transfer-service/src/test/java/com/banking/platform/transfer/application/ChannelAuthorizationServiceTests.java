package com.banking.platform.transfer.application;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.banking.platform.transfer.integration.IdentityPrincipalClient;

class ChannelAuthorizationServiceTests {
    private final ChannelAuthorizationService service =
            new ChannelAuthorizationService();

    @Test
    void retailSubmitRequiresMatchingAccountAndBranchGrants() {
        UUID accountA = UUID.randomUUID();
        UUID accountB = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        Jwt jwt = jwt(Map.of(
                "account_grants", List.of(
                        grant("account:read", "ACCOUNT", accountA),
                        grant("account:read", "ACCOUNT", accountB)),
                "branch_grants", List.of(
                        grant("branch:read", "BRANCH", branchId))));

        assertDoesNotThrow(() -> service.requireRetailSubmit(
                jwt, branchId, accountA, accountB));
    }

    @Test
    void outOfScopeBranchIsDenied() {
        UUID accountA = UUID.randomUUID();
        UUID accountB = UUID.randomUUID();
        Jwt jwt = jwt(Map.of(
                "account_grants", List.of(
                        grant("account:read", "ACCOUNT", accountA),
                        grant("account:read", "ACCOUNT", accountB)),
                "branch_grants", List.of()));

        assertThrows(AccessDeniedException.class,
                () -> service.requireRetailSubmit(
                        jwt, UUID.randomUUID(), accountA, accountB));
    }

    @Test
    void identitySubmitGrantIsRequired() {
        UUID partyId = UUID.randomUUID();
        UUID accountA = UUID.randomUUID();
        UUID accountB = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        IdentityPrincipalClient identity = mock(IdentityPrincipalClient.class);
        when(identity.get("test")).thenReturn(
                new IdentityPrincipalClient.IdentityPrincipal(
                        UUID.randomUUID(), partyId, "ACTIVE", List.of()));
        ChannelAuthorizationService identityService =
                new ChannelAuthorizationService(identity);
        Jwt jwt = jwt(Map.of(
                "account_grants", List.of(
                        grant("account:read", "ACCOUNT", accountA),
                        grant("account:read", "ACCOUNT", accountB)),
                "branch_grants", List.of(
                        grant("branch:read", "BRANCH", branchId))));

        assertThrows(AccessDeniedException.class,
                () -> identityService.requireRetailSubmit(
                        jwt, branchId, accountA, accountB));
    }

    @Test
    void activeSelfTransferSubmitGrantIsAccepted() {
        UUID partyId = UUID.randomUUID();
        UUID accountA = UUID.randomUUID();
        UUID accountB = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        IdentityPrincipalClient identity = mock(IdentityPrincipalClient.class);
        when(identity.get("test")).thenReturn(
                new IdentityPrincipalClient.IdentityPrincipal(
                        UUID.randomUUID(), partyId, "ACTIVE",
                        List.of(new IdentityPrincipalClient.IdentityPrincipal.Grant(
                                "transfer:submit", "SELF", partyId.toString()))));
        ChannelAuthorizationService identityService =
                new ChannelAuthorizationService(identity);
        Jwt jwt = jwt(Map.of(
                "account_grants", List.of(
                        grant("account:read", "ACCOUNT", accountA),
                        grant("account:read", "ACCOUNT", accountB)),
                "branch_grants", List.of(
                        grant("branch:read", "BRANCH", branchId))));

        assertDoesNotThrow(() -> identityService.requireRetailSubmit(
                jwt, branchId, accountA, accountB));
    }

    private Map<String, String> grant(String permission,
                                      String scopeType,
                                      UUID scopeId) {
        return Map.of("permission", permission,
                "scopeType", scopeType,
                "scopeId", scopeId.toString());
    }

    private Jwt jwt(Map<String, Object> claims) {
        return Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject("tester")
                .claims(values -> values.putAll(claims))
                .build();
    }
}
