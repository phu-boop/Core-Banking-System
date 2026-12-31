package com.banking.platform.ledger.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LedgerSecurityPropertiesTests {
    @Test
    void requiresIssuerJwkSetAndAudience() {
        assertMissing(() -> new LedgerSecurityProperties("", "https://idp.example/jwks", "ledger", false));
        assertMissing(() -> new LedgerSecurityProperties("https://idp.example", " ", "ledger", false));
        assertMissing(() -> new LedgerSecurityProperties("https://idp.example", "https://idp.example/jwks", "", false));
    }

    @Test
    void acceptsHttpsWithoutHttpRelaxation() {
        LedgerSecurityProperties properties = new LedgerSecurityProperties(
                "https://idp.example/realms/banking",
                "https://idp.example/realms/banking/protocol/openid-connect/certs",
                "ledger-service", false);

        assertEquals("ledger-service", properties.audience());
        assertEquals("https://idp.example/realms/banking", properties.issuerUri());
    }

    @Test
    void acceptsHttpOnlyWhenExplicitlyAllowed() {
        LedgerSecurityProperties properties = new LedgerSecurityProperties(
                "http://issuer.test", "http://issuer.test/jwks", "ledger-service", true);

        assertEquals("http://issuer.test", properties.issuerUri());
    }

    @Test
    void rejectsInvalidOrCredentialedUris() {
        assertInvalid(() -> new LedgerSecurityProperties(
                "http://issuer.test", "https://idp.example/jwks", "ledger", false));
        assertInvalid(() -> new LedgerSecurityProperties(
                "https://idp.example", "relative/jwks", "ledger", false));
        assertInvalid(() -> new LedgerSecurityProperties(
                "https://user:pass@idp.example", "https://idp.example/jwks", "ledger", false));
        assertInvalid(() -> new LedgerSecurityProperties(
                "https://idp.example", "https://user:pass@idp.example/jwks", "ledger", true));
    }

    @Test
    void redactsConfiguredValuesInToString() {
        LedgerSecurityProperties properties = new LedgerSecurityProperties(
                "https://idp.example/realms/banking",
                "https://idp.example/realms/banking/protocol/openid-connect/certs",
                "ledger-secret-audience", false);

        String text = properties.toString();
        assertTrue(text.contains("<configured>"));
        assertTrue(!text.contains("ledger-secret-audience"));
    }

    private void assertMissing(Runnable construction) {
        IllegalStateException error = assertThrows(IllegalStateException.class, construction::run);
        assertTrue(error.getMessage().contains("is missing"));
    }

    private void assertInvalid(Runnable construction) {
        IllegalStateException error = assertThrows(IllegalStateException.class, construction::run);
        assertTrue(error.getMessage().contains("must be an absolute"));
    }
}
