package com.banking.platform.cash.integration;

import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class IdentityPrincipalClient {
    private final RestClient restClient;

    public IdentityPrincipalClient(
            @Value("${cash.identity.base-url:http://localhost:8080}") String baseUrl,
            @Value("${cash.identity.allow-http:false}") boolean allowHttp,
            RestClient.Builder builder) {
        validateBaseUrl(baseUrl, allowHttp, "IDENTITY_SERVICE_BASE_URL");
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public IdentityPrincipal currentPrincipal(String accessToken) {
        try {
            IdentityPrincipal principal = restClient.get()
                    .uri("/v1/identity/me")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(IdentityPrincipal.class);
            if (principal == null || principal.userId() == null || principal.grants() == null) {
                throw new IdentityServiceUnavailableException("Incomplete principal response");
            }
            return principal;
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 401 || ex.getStatusCode().value() == 403) {
                throw new org.springframework.security.access.AccessDeniedException(
                        "Identity authorization rejected");
            }
            throw new IdentityServiceUnavailableException("Identity service returned " + ex.getStatusCode(), ex);
        } catch (RestClientException ex) {
            throw new IdentityServiceUnavailableException("Identity service unavailable", ex);
        }
    }

    private static void validateBaseUrl(String baseUrl, boolean allowHttp, String name) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalStateException("Required base URL " + name + " is missing");
        }
        URI uri = URI.create(baseUrl);
        if (!uri.isAbsolute() || uri.getHost() == null
                || (!"https".equalsIgnoreCase(uri.getScheme())
                        && !(allowHttp && "http".equalsIgnoreCase(uri.getScheme())))
                || uri.getUserInfo() != null) {
            throw new IllegalStateException(name + " must be a valid " + (allowHttp ? "HTTP(S)" : "HTTPS") + " URI");
        }
    }

    public record IdentityPrincipal(UUID userId, UUID partyId, String status, List<IdentityGrant> grants) {}
    public record IdentityGrant(String permission, String scopeType, String scopeId) {}
    public static class IdentityServiceUnavailableException extends RuntimeException {
        public IdentityServiceUnavailableException(String message) { super(message); }
        public IdentityServiceUnavailableException(String message, Throwable cause) { super(message, cause); }
    }
}
