package com.banking.platform.identityprovisioner.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ProvisionerRetailSeedPropertiesTests {
    @Test
    void refusesToEnableRetailSeedAgainstNonLoopbackTargets() {
        assertThatThrownBy(() -> properties("https://keycloak.example"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("local core-banking Keycloak issuer");
        assertThatThrownBy(() -> properties("http://localhost:8180/realms/core-banking",
                "https://party.example"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PARTY_SERVICE_BASE_URL");
    }

    @Test
    void redactsConfiguredSecretsFromPropertiesToString() {
        String rendered = properties("http://localhost:8180/realms/core-banking")
                .toString();

        assertThat(rendered)
                .doesNotContain("local-seed-password-123")
                .doesNotContain("party-seeder-secret-123")
                .contains("secrets=<redacted>");
    }

    private static ProvisionerRetailSeedProperties properties(String issuer) {
        return properties(issuer, "http://localhost:8081");
    }

    private static ProvisionerRetailSeedProperties properties(
            String issuer, String partyServiceUrl) {
        return new ProvisionerRetailSeedProperties(
                true, "local", "core-banking", issuer, partyServiceUrl,
                "http://localhost:8085", "http://localhost:8180",
                "local-seed-password-123", "party-seeder", "party-seeder-secret-123",
                "account-seeder", "account-seeder-secret-123",
                "keycloak-seeder", "keycloak-seeder-secret-123");
    }
}
