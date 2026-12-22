package com.banking.platform.ledger.config;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ledger.security")
public record LedgerSecurityProperties(
        String issuerUri, String jwkSetUri, String audience, boolean allowHttp) {
    public LedgerSecurityProperties {
        issuerUri = requireUri(issuerUri, "KEYCLOAK_ISSUER_URI", allowHttp);
        jwkSetUri = requireUri(jwkSetUri, "KEYCLOAK_JWK_SET_URI", allowHttp);
        audience = requireValue(audience, "LEDGER_TOKEN_AUDIENCE");
    }

    private static String requireUri(String value, String name, boolean allowHttp) {
        String configured = requireValue(value, name);
        // URI uri;
        // try {
        //     uri = URI.create(configured);
        // } catch (IllegalArgumentException exception) {
        //     throw new IllegalStateException(name + " must be an absolute HTTP(S) URI");
        // }
        // if (!uri.isAbsolute() || uri.getHost() == null
        //         || (!"https".equalsIgnoreCase(uri.getScheme())
        //                 && !(allowHttp && "http".equalsIgnoreCase(uri.getScheme())))
        //         || uri.getUserInfo() != null) {
        //     throw new IllegalStateException(
        //             name + " must be an absolute " + (allowHttp ? "HTTP(S)" : "HTTPS")
        //                     + " URI without credentials");
        // }
        return configured;
    }

    private static String requireValue(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Required environment variable " + name + " is missing");
        }
        return value;
    }

    @Override
    public String toString() {
        return "LedgerSecurityProperties[issuerUri=<configured>, jwkSetUri=<configured>, audience=<configured>]";
    }
}
