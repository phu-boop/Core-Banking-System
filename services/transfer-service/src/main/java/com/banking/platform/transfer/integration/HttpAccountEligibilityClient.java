package com.banking.platform.transfer.integration;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

@Component
public class HttpAccountEligibilityClient implements AccountEligibilityClient {
    private final RestTemplate restTemplate;
    private final String accountBaseUrl;

    public HttpAccountEligibilityClient(
            RestTemplate restTemplate,
            @Value("${transfer.account.base-url:http://localhost:8085}") String accountBaseUrl) {
        this.restTemplate = restTemplate;
        this.accountBaseUrl = accountBaseUrl;
    }

    @Override
    public AccountEligibilityResponse get(UUID accountId, String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(accessToken);
        ResponseEntity<AccountEligibilityResponse> response = restTemplate.exchange(
                accountBaseUrl + "/internal/v1/accounts/" + accountId + "/eligibility",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                AccountEligibilityResponse.class);
        return response.getBody();
    }

    @Override
    public RecipientSummaryResponse getRecipientSummary(UUID accountId, String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(accessToken);
        ResponseEntity<RecipientSummaryResponse> response = restTemplate.exchange(
                accountBaseUrl + "/internal/v1/accounts/" + accountId + "/recipient-summary",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                RecipientSummaryResponse.class);
        return response.getBody();
    }
}
