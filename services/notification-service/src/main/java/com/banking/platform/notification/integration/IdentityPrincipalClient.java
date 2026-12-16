package com.banking.platform.notification.integration;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

@Component
public class IdentityPrincipalClient {
    private final RestTemplate restTemplate;
    private final String identityBaseUrl;

    public IdentityPrincipalClient(
            RestTemplate restTemplate,
            @Value("${notification.identity.base-url}") String identityBaseUrl) {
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

    public record IdentityPrincipal(UUID userId) {
    }
}
