package com.banking.platform.transfer.config;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "transfer.ledger")
public record TransferLedgerClientProperties(String baseUrl, boolean allowHttp) {
    public TransferLedgerClientProperties {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("Required environment variable LEDGER_BASE_URL is missing");
        }

        URI uri;
        try {
            uri = URI.create(baseUrl);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("LEDGER_BASE_URL must be an absolute HTTP(S) URI", exception);
        }

        boolean validScheme = "https".equalsIgnoreCase(uri.getScheme())
                || (allowHttp && "http".equalsIgnoreCase(uri.getScheme()));
        if (!uri.isAbsolute()
                || uri.getHost() == null
                || !validScheme
                || uri.getUserInfo() != null
                || uri.getQuery() != null
                || uri.getFragment() != null) {
            throw new IllegalStateException(
                    "LEDGER_BASE_URL must be HTTPS, or HTTP when explicitly enabled");
        }

        baseUrl = uri.toString().replaceAll("/+$", "");
    }
}
