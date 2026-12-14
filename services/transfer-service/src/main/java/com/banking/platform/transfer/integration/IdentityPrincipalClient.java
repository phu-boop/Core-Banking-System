package com.banking.platform.transfer.integration;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

@Component
public class IdentityPrincipalClient {
    private final RestTemplate restTemplate;
    private final String identityBaseUrl;

    public IdentityPrincipalClient(
            RestTemplate restTemplate,
            @Value("${transfer.identity.base-url:http://localhost:8081}") String identityBaseUrl) {
        this.restTemplate = restTemplate;
        this.identityBaseUrl = identityBaseUrl;
    }

    public IdentityPrincipal get(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        ResponseEntity<IdentityPrincipal> response = restTemplate.exchange(
                identityBaseUrl + "/v1/identity/me",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                IdentityPrincipal.class);
        return response.getBody();
    }

    public record IdentityPrincipal(
            UUID userId,
            UUID partyId,
            String status,
            java.util.List<Grant> grants) {
        public record Grant(String permission, String scopeType, String scopeId) {
        }
    }
}
