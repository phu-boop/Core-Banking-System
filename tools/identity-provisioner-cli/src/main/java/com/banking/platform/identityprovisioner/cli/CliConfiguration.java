package com.banking.platform.identityprovisioner.cli;

import java.net.URI;
import java.util.Locale;

public record CliConfiguration(URI issuerUri, URI apiBaseUri, String clientId) {
    public CliConfiguration {
        issuerUri = validate(issuerUri, "issuer");
        apiBaseUri = validate(apiBaseUri, "API base URL");
        if (clientId == null || clientId.isBlank() || clientId.length() > 128
                || clientId.chars().anyMatch(Character::isWhitespace)) {
            throw new ProvisionerCliException(
                    "Client ID must be non-empty, contain no whitespace, and be at most 128 characters");
        }
        clientId = clientId.trim();
    }

    public static CliConfiguration fromEnvironment(
            String issuerOverride, String apiUrlOverride, String clientIdOverride) {
        String issuer = firstNonBlank(issuerOverride, System.getenv("KEYCLOAK_ISSUER_URI"));
        String apiUrl = firstNonBlank(
                apiUrlOverride,
                System.getenv("IDENTITY_PROVISIONER_API_URL"),
                "http://localhost:8084");
        String clientId = firstNonBlank(
                clientIdOverride,
                System.getenv("IDENTITY_PROVISIONER_CLI_CLIENT_ID"),
                "identity-provisioner-cli");
        if (issuer == null) {
            throw new ProvisionerCliException(
                    "Set KEYCLOAK_ISSUER_URI or pass --issuer with the Keycloak realm URL");
        }
        try {
            return new CliConfiguration(URI.create(issuer), URI.create(apiUrl), clientId);
        } catch (IllegalArgumentException exception) {
            throw new ProvisionerCliException("Issuer and API URL must be valid absolute URLs", exception);
        }
    }

    public URI deviceAuthorizationEndpoint() {
        return appendPath(issuerUri, "/protocol/openid-connect/auth/device");
    }

    public URI tokenEndpoint() {
        return appendPath(issuerUri, "/protocol/openid-connect/token");
    }

    public URI provisioningEndpoint(String path) {
        return internalEndpoint("/internal/v1/provisioning" + path);
    }

    public URI internalEndpoint(String path) {
        return appendPath(apiBaseUri, path);
    }

    private static URI appendPath(URI base, String suffix) {
        String value = base.toString().replaceAll("/+$", "") + suffix;
        return URI.create(value);
    }

    private static URI validate(URI uri, String name) {
        if (uri == null || !uri.isAbsolute() || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
            throw new ProvisionerCliException(name + " must be an absolute URL without credentials or query");
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        if ("https".equals(scheme)) {
            return uri;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if ("http".equals(scheme) && isLoopbackHost(host)) {
            return uri;
        }
        throw new ProvisionerCliException(
                name + " must use HTTPS; HTTP is allowed only for localhost development");
    }

    private static boolean isLoopbackHost(String host) {
        return "localhost".equals(host) || "127.0.0.1".equals(host)
                || "::1".equals(host) || "[::1]".equals(host);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }
}
