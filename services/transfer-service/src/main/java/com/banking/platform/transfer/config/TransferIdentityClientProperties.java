package com.banking.platform.transfer.config;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "transfer.identity")
public record TransferIdentityClientProperties(String baseUrl, boolean allowHttp) {
    public TransferIdentityClientProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("Required environment variable TRANSFER_IDENTITY_BASE_URL is missing");
        }

        URI uri;
        try {
            uri = URI.create(baseUrl);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "TRANSFER_IDENTITY_BASE_URL must be an absolute HTTP(S) URI", exception);
        }

        String host = uri.getHost();
        boolean localHttp = allowHttp
                && "http".equalsIgnoreCase(uri.getScheme())
                && ("localhost".equalsIgnoreCase(host)
                        || "127.0.0.1".equals(host)
                        || "::1".equals(host)
                        || "[::1]".equals(host));
        if (!uri.isAbsolute()
                || host == null
                || (!"https".equalsIgnoreCase(uri.getScheme()) && !localHttp)
                || uri.getUserInfo() != null
                || uri.getQuery() != null
                || uri.getFragment() != null) {
            throw new IllegalStateException(
                    "TRANSFER_IDENTITY_BASE_URL must be an absolute HTTPS URI without credentials");
        }

        baseUrl = uri.toString().replaceAll("/+$", "");
    }
}
