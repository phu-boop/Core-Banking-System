package com.banking.platform.cash.integration;

import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class HttpAccountEligibilityClient implements AccountEligibilityClient {
    private final RestClient restClient;
    private final ObjectProvider<OAuth2AuthorizedClientManager> clientManagerProvider;

    public HttpAccountEligibilityClient(
            @Value("${cash.account.base-url:http://localhost:8085}") String baseUrl,
            RestClient.Builder builder,
            ObjectProvider<OAuth2AuthorizedClientManager> clientManagerProvider) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.clientManagerProvider = clientManagerProvider;
    }

    @Override
    public StaffAccountEligibility getEligibility(UUID accountId, String correlationId) {
        String token = serviceToken();
        try {
            var request = restClient.get()
                    .uri("/internal/v1/accounts/{accountId}/staff-eligibility", accountId)
                    .header("X-Correlation-Id", correlationId == null ? "" : correlationId);
            if (token != null && !token.isBlank()) {
                request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            }
            return request.retrieve().body(StaffAccountEligibility.class);
        } catch (HttpClientErrorException.NotFound ex) {
            return null;
        }
    }

    private String serviceToken() {
        OAuth2AuthorizedClientManager manager = clientManagerProvider.getIfAvailable();
        if (manager == null) return null;
        OAuth2AuthorizedClient client = manager.authorize(
                OAuth2AuthorizeRequest.withClientRegistrationId("account-service")
                        .principal("cash-service")
                        .build());
        return client != null && client.getAccessToken() != null
                ? client.getAccessToken().getTokenValue()
                : null;
    }
}
