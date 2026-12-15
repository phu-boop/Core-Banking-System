package com.banking.platform.transfer.application;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.banking.platform.transfer.integration.IdentityPrincipalClient;

class ChannelAuthorizationServiceTests {
    @Test
    void retailSubmitRequiresMatchingIdentityAccountAndBranchGrants() {
        UUID partyId = UUID.randomUUID();
        UUID accountA = UUID.randomUUID();
        UUID accountB = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        ChannelAuthorizationService service = identityService(partyId, List.of(
                grant("transfer:submit", "SELF", partyId),
                grant("account:read", "ACCOUNT", accountA),
                grant("account:read", "ACCOUNT", accountB),
                grant("branch:read", "BRANCH", branchId)));

        assertDoesNotThrow(() -> service.requireRetailSubmit(
                jwt(Map.of()), branchId, accountA, accountB));
    }

    @Test
    void outOfScopeBranchIsDenied() {
        UUID partyId = UUID.randomUUID();
        UUID accountA = UUID.randomUUID();
        UUID accountB = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        ChannelAuthorizationService service = identityService(partyId, List.of(
                grant("transfer:submit", "SELF", partyId),
                grant("account:read", "ACCOUNT", accountA),
                grant("account:read", "ACCOUNT", accountB),
                grant("branch:read", "BRANCH", UUID.randomUUID())));

        assertThrows(AccessDeniedException.class,
                () -> service.requireRetailSubmit(
                        jwt(Map.of()), branchId, accountA, accountB));
    }

    @Test
    void jwtScopedClaimsDoNotReplaceIdentityGrants() {
        UUID partyId = UUID.randomUUID();
        UUID accountA = UUID.randomUUID();
        UUID accountB = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        ChannelAuthorizationService service = identityService(partyId, List.of(
                grant("transfer:submit", "SELF", partyId)));
        Jwt jwt = jwt(Map.of(
                "account_grants", List.of(
                        Map.of("permission", "account:read", "scopeType", "ACCOUNT",
                                "scopeId", accountA.toString()),
                        Map.of("permission", "account:read", "scopeType", "ACCOUNT",
                                "scopeId", accountB.toString())),
                "branch_grants", List.of(
                        Map.of("permission", "branch:read", "scopeType", "BRANCH",
                                "scopeId", branchId.toString()))));

        assertThrows(AccessDeniedException.class,
                () -> service.requireRetailSubmit(jwt, branchId, accountA, accountB));
    }

    @Test
    void identitySubmitGrantIsRequired() {
        UUID partyId = UUID.randomUUID();
        UUID accountA = UUID.randomUUID();
        UUID accountB = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        ChannelAuthorizationService service = identityService(partyId, List.of(
                grant("account:read", "ACCOUNT", accountA),
                grant("account:read", "ACCOUNT", accountB),
                grant("branch:read", "BRANCH", branchId)));

        assertThrows(AccessDeniedException.class,
                () -> service.requireRetailSubmit(
                        jwt(Map.of()), branchId, accountA, accountB));
    }

    @Test
    void transferSubmitterCanReadOwnTransferWithoutGlobalReadPermission() {
        ChannelAuthorizationService service = identityService(UUID.randomUUID(), List.of());

        assertDoesNotThrow(() ->
                service.requireTransferRead(jwt(Map.of()), UUID.randomUUID(), true));
    }

    @Test
    void otherPrincipalCannotReadTransferWithoutReadPermission() {
        ChannelAuthorizationService service = identityService(UUID.randomUUID(), List.of());

        assertThrows(AccessDeniedException.class,
                () -> service.requireTransferRead(jwt(Map.of()), UUID.randomUUID(), false));
    }

    @Test
    void globalTransferReadPermissionStillAllowsOperationsAccess() {
        ChannelAuthorizationService service = identityService(UUID.randomUUID(), List.of());
        Jwt jwt = jwt(Map.of("transfer_permissions", List.of("transfer:read")));

        assertDoesNotThrow(() ->
                service.requireTransferRead(jwt, UUID.randomUUID(), false));
    }

    @Test
    void activeSelfTransferSubmitGrantIsAcceptedWithResourceScopedGrants() {
        UUID partyId = UUID.randomUUID();
        UUID accountA = UUID.randomUUID();
        UUID accountB = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        ChannelAuthorizationService service = identityService(partyId, List.of(
                grant("transfer:submit", "SELF", partyId),
                grant("account:read", "ACCOUNT", accountA),
                grant("account:read", "ACCOUNT", accountB),
                grant("branch:read", "BRANCH", branchId)));

        assertDoesNotThrow(() -> service.requireRetailSubmit(
                jwt(Map.of()), branchId, accountA, accountB));
    }

    @Test
    void logsMissingPermissionsWithoutLoggingResourceIdentifiers() {
        UUID partyId = UUID.randomUUID();
        UUID accountA = UUID.randomUUID();
        UUID accountB = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        ChannelAuthorizationService service = identityService(partyId, List.of());
        Logger logger = (Logger) LoggerFactory.getLogger(ChannelAuthorizationService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThrows(AccessDeniedException.class,
                    () -> service.requireRetailSubmit(
                            jwt(Map.of()), branchId, accountA, accountB));
        } finally {
            logger.detachAppender(appender);
        }

        assertTrue(appender.list.size() == 1);
        String message = appender.list.get(0).getFormattedMessage();
        assertTrue(message.contains("transfer:submit (SELF scope)"));
        assertTrue(message.contains("account:read or account:manage (source, ACCOUNT scope)"));
        assertTrue(message.contains(
                "account:read or account:manage (destination, ACCOUNT scope)"));
        assertTrue(message.contains(
                "branch:read or branch:manage (processing branch, BRANCH scope)"));
        assertFalse(message.contains(accountA.toString()));
        assertFalse(message.contains(accountB.toString()));
        assertFalse(message.contains(branchId.toString()));
    }

    private ChannelAuthorizationService identityService(
            UUID partyId, List<IdentityPrincipalClient.IdentityPrincipal.Grant> grants) {
        IdentityPrincipalClient identity = mock(IdentityPrincipalClient.class);
        when(identity.get("test")).thenReturn(
                new IdentityPrincipalClient.IdentityPrincipal(
                        UUID.randomUUID(), partyId, grants));
        return new ChannelAuthorizationService(identity);
    }

    private IdentityPrincipalClient.IdentityPrincipal.Grant grant(
            String permission, String scopeType, UUID scopeId) {
        return new IdentityPrincipalClient.IdentityPrincipal.Grant(
                permission, scopeType, scopeId.toString());
    }

    private Jwt jwt(Map<String, Object> claims) {
        return Jwt.withTokenValue("test")
                .header("alg", "none")
                .subject("tester")
                .claims(values -> values.putAll(claims))
                .build();
    }
}
