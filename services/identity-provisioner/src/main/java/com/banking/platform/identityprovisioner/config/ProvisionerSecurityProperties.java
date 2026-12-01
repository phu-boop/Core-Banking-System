package com.banking.platform.identityprovisioner.config;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "provisioner.security")
public record ProvisionerSecurityProperties(
        String issuerUri,
        String jwkSetUri,
        String audience,
        String cliClientId,
        boolean allowHttp) {

    public ProvisionerSecurityProperties {
        issuerUri = requireUri(issuerUri, "KEYCLOAK_ISSUER_URI", allowHttp);
        jwkSetUri = requireUri(jwkSetUri, "KEYCLOAK_JWK_SET_URI", allowHttp);
        audience = requireValue(audience, "IDENTITY_PROVISIONER_AUDIENCE");
        cliClientId = requireValue(cliClientId, "IDENTITY_PROVISIONER_CLI_CLIENT_ID");
    }

    private static String requireUri(String value, String name, boolean allowHttp) {
        String configured = requireValue(value, name);
        URI uri;
        try {
            uri = URI.create(configured);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(name + " must be an absolute URI");
        }
        if (!uri.isAbsolute() || uri.getHost() == null || uri.getUserInfo() != null
                || (!"https".equalsIgnoreCase(uri.getScheme())
                        && !(allowHttp && "http".equalsIgnoreCase(uri.getScheme())
                                && isLoopbackHost(uri.getHost())))) {
            throw new IllegalStateException(name + " must be an absolute secure URI without credentials");
        }
        return configured;
    }

    private static boolean isLoopbackHost(String host) {
        return "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host)
                || "::1".equals(host) || "[::1]".equals(host);
    }

    private static String requireValue(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required environment variable " + name + " is missing");
        }
        return value;
    }

    @Override
    public String toString() {
        return "ProvisionerSecurityProperties[issuerUri=<configured>, jwkSetUri=<configured>, "
                + "audience=<configured>, cliClientId=<configured>]";
    }
}
