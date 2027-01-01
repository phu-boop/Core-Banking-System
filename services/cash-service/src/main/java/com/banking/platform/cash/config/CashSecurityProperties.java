package com.banking.platform.cash.config;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "cash.security")
public record CashSecurityProperties(
        String issuerUri,
        String jwkSetUri,
        String audience,
        boolean allowHttp) {
    public CashSecurityProperties {
        issuerUri = requireUri(issuerUri, "KEYCLOAK_ISSUER_URI", allowHttp);
        jwkSetUri = requireUri(jwkSetUri, "KEYCLOAK_JWK_SET_URI", allowHttp);
        if (audience == null || audience.isBlank()) {
            throw new IllegalStateException("Required environment variable CASH_TOKEN_AUDIENCE is missing");
        }
    }

    private static String requireUri(String value, String name, boolean allowHttp) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required environment variable " + name + " is missing");
        }
        URI uri = URI.create(value);
        if (!uri.isAbsolute() || uri.getHost() == null
                || (!"https".equalsIgnoreCase(uri.getScheme())
                        && !(allowHttp && "http".equalsIgnoreCase(uri.getScheme())))
                || uri.getUserInfo() != null) {
            throw new IllegalStateException(
                    name + " must be an absolute " + (allowHttp ? "HTTP(S)" : "HTTPS") + " URI without credentials");
        }
        return value;
    }
}
