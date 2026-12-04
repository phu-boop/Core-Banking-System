package com.banking.platform.identityprovisioner.config;

import java.net.URI;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "provisioner.retail-seed")
public record ProvisionerRetailSeedProperties(
        boolean enabled,
        String targetEnvironment,
        String realm,
        String issuerUri,
        String partyServiceUrl,
        String accountServiceUrl,
        String keycloakAdminUrl,
        String temporaryPassword,
        String partyClientId,
        String partyClientSecret,
        String accountClientId,
        String accountClientSecret,
        String keycloakAdminClientId,
        String keycloakAdminClientSecret) {

    public ProvisionerRetailSeedProperties {
        if (enabled) {
            if (!"local".equals(targetEnvironment)) {
                throw new IllegalStateException(
                        "Retail seed is restricted to SEED_TARGET_ENVIRONMENT=local");
            }
            if (!"core-banking".equals(realm)) {
                throw new IllegalStateException("Retail seed is restricted to the core-banking realm");
            }
            validateLocalIssuer(issuerUri, realm);
            validateLocalUrl(partyServiceUrl, "PARTY_SERVICE_BASE_URL");
            validateLocalUrl(accountServiceUrl, "ACCOUNT_SERVICE_BASE_URL");
            validateLocalUrl(keycloakAdminUrl, "KEYCLOAK_ADMIN_API_BASE_URL");
            requireSecret(temporaryPassword, "IDENTITY_PROVISIONER_DEMO_TEMP_PASSWORD");
            requireSecret(partyClientSecret, "IDENTITY_PROVISIONER_PARTY_CLIENT_SECRET");
            requireSecret(accountClientSecret, "IDENTITY_PROVISIONER_ACCOUNT_CLIENT_SECRET");
            requireSecret(keycloakAdminClientSecret, "IDENTITY_PROVISIONER_ADMIN_CLIENT_SECRET");
            requireText(partyClientId, "IDENTITY_PROVISIONER_PARTY_CLIENT_ID");
            requireText(accountClientId, "IDENTITY_PROVISIONER_ACCOUNT_CLIENT_ID");
            requireText(keycloakAdminClientId, "IDENTITY_PROVISIONER_ADMIN_CLIENT_ID");
        }
    }

    public String tokenUri() {
        return issuerUri.replaceAll("/+$", "") + "/protocol/openid-connect/token";
    }

    private static void validateLocalIssuer(String value, String realm) {
        URI uri = parse(value, "KEYCLOAK_ISSUER_URI");
        if (!isLoopback(uri) || !List.of("http", "https").contains(uri.getScheme())
                || !("/realms/" + realm).equals(uri.getPath())) {
            throw new IllegalStateException(
                    "Retail seed requires the local core-banking Keycloak issuer");
        }
    }

    private static void validateLocalUrl(String value, String name) {
        URI uri = parse(value, name);
        if (!isLoopback(uri) || !List.of("http", "https").contains(uri.getScheme())
                || uri.getPath() != null && !uri.getPath().isEmpty()) {
            throw new IllegalStateException(name + " must point to a local service base URL");
        }
    }

    private static URI parse(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required environment variable " + name + " is missing");
        }
        try {
            URI uri = URI.create(value);
            if (!uri.isAbsolute() || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getQuery() != null || uri.getFragment() != null) {
                throw new IllegalStateException(name + " must be an absolute URL without credentials");
            }
            return uri;
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(name + " must be a valid absolute URL");
        }
    }

    private static boolean isLoopback(URI uri) {
        return "localhost".equalsIgnoreCase(uri.getHost())
                || "127.0.0.1".equals(uri.getHost())
                || "::1".equals(uri.getHost());
    }

    private static void requireSecret(String value, String name) {
        if (value == null || value.length() < 16) {
            throw new IllegalStateException(name + " must be set to a local-only value");
        }
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required environment variable " + name + " is missing");
        }
    }

    @Override
    public String toString() {
        return "ProvisionerRetailSeedProperties[enabled=" + enabled
                + ", targetEnvironment=" + targetEnvironment
                + ", realm=" + realm
                + ", urls=<configured>, clients=<configured>, secrets=<redacted>]";
    }
}
