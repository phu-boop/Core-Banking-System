package com.banking.platform.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.banking.platform.account.integration.IdentityGrant;
import com.banking.platform.account.integration.IdentityPrincipal;
import com.banking.platform.account.integration.IdentityPrincipalClient;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

class AccountOpeningAuthorizationServiceTests {
    private static final UUID BRANCH_A = UUID.randomUUID();
    private static final UUID BRANCH_B = UUID.randomUUID();
    private static final UUID USER_1 = UUID.randomUUID();
    private static final UUID USER_2 = UUID.randomUUID();

    private final IdentityPrincipalClient identityClient = mock(IdentityPrincipalClient.class);
    private final AccountOpeningAuthorizationService auth =
            new AccountOpeningAuthorizationService(identityClient);

    @Test
    void allowsRequestOnlyWithMatchingBranchScopedGrant() {
        IdentityPrincipal teller = principal(USER_1,
                new IdentityGrant("account-opening:request", "BRANCH", BRANCH_A.toString()));

        auth.requireRequest(teller, BRANCH_A);
        assertThatThrownBy(() -> auth.requireRequest(teller, BRANCH_B))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void rejectsSelfAccountCreateGrantForBranchRequest() {
        IdentityPrincipal customer = principal(USER_1,
                new IdentityGrant("account:create", "SELF", USER_1.toString()));

        assertThatThrownBy(() -> auth.requireRequest(customer, BRANCH_A))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> auth.requireApprove(customer, BRANCH_A))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> auth.requireList(customer, BRANCH_A))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void enforcesMakerCheckerByBothUserIdAndActor() {
        IdentityPrincipal sameUser = principal(USER_1);
        assertThatThrownBy(() -> auth.assertMakerChecker(
                sameUser, "issuer/other", USER_1, "issuer/teller"))
                .isInstanceOf(AccountOpeningAuthorizationService.MakerCheckerViolationException.class);

        IdentityPrincipal sameActor = principal(USER_2);
        assertThatThrownBy(() -> auth.assertMakerChecker(
                sameActor, "issuer/teller", USER_1, "issuer/teller"))
                .isInstanceOf(AccountOpeningAuthorizationService.MakerCheckerViolationException.class);

        auth.assertMakerChecker(principal(USER_2), "issuer/manager", USER_1, "issuer/teller");
    }

    @Test
    void canReadAllowsBranchRolesOrInitiatorOnly() {
        IdentityPrincipal reader = principal(USER_2,
                new IdentityGrant("account-opening:read", "BRANCH", BRANCH_A.toString()));
        IdentityPrincipal initiator = principal(USER_1);
        IdentityPrincipal outsider = principal(USER_2,
                new IdentityGrant("account-opening:read", "BRANCH", BRANCH_B.toString()));

        assertThat(auth.canRead(reader, BRANCH_A, USER_1)).isTrue();
        assertThat(auth.canRead(initiator, BRANCH_A, USER_1)).isTrue();
        assertThat(auth.canRead(outsider, BRANCH_A, USER_1)).isFalse();
    }

    @Test
    void resolvesPrincipalFromIdentityServiceWithoutTrustingJwtClaims() {
        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "none")
                .subject("teller")
                .issuer("https://issuer.example")
                .claim("account-opening:approve", true)
                .build();
        IdentityPrincipal expected = principal(USER_1,
                new IdentityGrant("account-opening:request", "BRANCH", BRANCH_A.toString()));
        when(identityClient.currentPrincipal("tok")).thenReturn(expected);

        IdentityPrincipal resolved = auth.resolvePrincipal(jwt);
        assertThat(resolved).isEqualTo(expected);
        assertThatThrownBy(() -> auth.requireApprove(resolved, BRANCH_A))
                .isInstanceOf(AccessDeniedException.class);
    }

    private IdentityPrincipal principal(UUID userId, IdentityGrant... grants) {
        return new IdentityPrincipal(userId, null, List.of(grants));
    }
}
