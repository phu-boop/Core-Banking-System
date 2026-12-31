package com.banking.platform.account.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AccountSecurityPropertiesTests {
    @Test
    void requiresIssuerJwkSetAndAudience() {
        assertMissing(() -> new AccountSecurityProperties("", "https://idp.example/jwks", "account", false));
        assertMissing(() -> new AccountSecurityProperties("https://idp.example", " ", "account", false));
        assertMissing(() -> new AccountSecurityProperties("https://idp.example", "https://idp.example/jwks", "", false));
    }

    @Test
    void acceptsHttpsWithoutHttpRelaxation() {
        AccountSecurityProperties properties = new AccountSecurityProperties(
                "https://idp.example/realms/banking",
                "https://idp.example/realms/banking/protocol/openid-connect/certs",
                "account-service", false);

        assertEquals("account-service", properties.audience());
        assertEquals("https://idp.example/realms/banking", properties.issuerUri());
    }

    @Test
    void acceptsHttpOnlyWhenExplicitlyAllowed() {
        AccountSecurityProperties properties = new AccountSecurityProperties(
                "http://issuer.test/realms/banking",
                "http://issuer.test/realms/banking/protocol/openid-connect/certs",
                "account-service", true);

        assertEquals("http://issuer.test/realms/banking", properties.issuerUri());
    }

    @Test
    void rejectsInvalidOrCredentialedUris() {
        assertInvalid(() -> new AccountSecurityProperties(
                "http://issuer.test", "https://idp.example/jwks", "account", false));
        assertInvalid(() -> new AccountSecurityProperties(
                "https://idp.example", "relative/jwks", "account", false));
        assertInvalid(() -> new AccountSecurityProperties(
                "https://user:pass@idp.example", "https://idp.example/jwks", "account", false));
        assertInvalid(() -> new AccountSecurityProperties(
                "https://idp.example", "https://user:pass@idp.example/jwks", "account", true));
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
