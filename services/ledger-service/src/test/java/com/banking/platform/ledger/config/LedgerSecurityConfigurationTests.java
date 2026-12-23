package com.banking.platform.ledger.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class LedgerSecurityConfigurationTests {
    private final LedgerSecurityConfiguration configuration = new LedgerSecurityConfiguration();
    private final LedgerSecurityProperties properties = new LedgerSecurityProperties(
            "https://issuer.example/realms/banking",
            "https://issuer.example/realms/banking/protocol/openid-connect/certs",
            "ledger-service",
            false);

    @Test
    void acceptsTokenWithConfiguredIssuerAudienceAndSubject() {
        var result = configuration.ledgerTokenValidator(properties)
                .validate(jwt("https://issuer.example/realms/banking",
                        List.of("ledger-service"), "service-account"));

        assertThat(result.hasErrors()).isFalse();
    }

    @Test
    void rejectsTokenWithWrongIssuerOrAudience() {
        var wrongIssuer = configuration.ledgerTokenValidator(properties)
                .validate(jwt("https://attacker.example/realms/banking",
                        List.of("ledger-service"), "service-account"));
        var wrongAudience = configuration.ledgerTokenValidator(properties)
                .validate(jwt("https://issuer.example/realms/banking",
                        List.of("account-service"), "service-account"));

        assertThat(wrongIssuer.hasErrors()).isTrue();
        assertThat(wrongAudience.hasErrors()).isTrue();
    }

    private Jwt jwt(String issuer, List<String> audience, String subject) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .issuer(issuer)
                .audience(audience)
                .subject(subject)
                .issuedAt(now.minusSeconds(5))
                .expiresAt(now.plusSeconds(60))
                .build();
    }
}
