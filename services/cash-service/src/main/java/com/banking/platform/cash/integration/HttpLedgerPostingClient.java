package com.banking.platform.cash.integration;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpLedgerPostingClient implements LedgerPostingClient {
    private final RestClient restClient;
    private final ObjectProvider<OAuth2AuthorizedClientManager> clientManagerProvider;

    public HttpLedgerPostingClient(
            @Value("${cash.ledger.base-url:http://localhost:8086}") String baseUrl,
            RestClient.Builder builder,
            ObjectProvider<OAuth2AuthorizedClientManager> clientManagerProvider) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.clientManagerProvider = clientManagerProvider;
    }

    @Override
    public PostedJournal postJournal(JournalCommand command, String actor, String correlationId) {
        String token = serviceToken();
        try {
            var request = restClient.post()
                    .uri("/internal/ledger/journals")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Actor", actor == null ? "cash-service" : actor)
                    .header("X-Correlation-Id", correlationId == null ? "" : correlationId)
                    .body(command);
            if (token != null && !token.isBlank()) {
                request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            }
            PostedJournal posted = request.retrieve().body(PostedJournal.class);
            if (posted == null || posted.journalId() == null) {
                throw new LedgerOutcomeUnknownException("Empty response from ledger-service", null);
            }
            return posted;
        } catch (HttpClientErrorException ex) {
            int code = ex.getStatusCode().value();
            if (code == 400 || code == 422 || code == 409) {
                throw new LedgerRejectedException("Ledger rejected posting (HTTP " + code + ")");
            }
            throw new LedgerOutcomeUnknownException("Ledger client status HTTP " + code, ex);
        } catch (RestClientException ex) {
            throw new LedgerOutcomeUnknownException("Ledger posting outcome unknown", ex);
        }
    }

    @Override
    public PostedJournal findByOperationKey(String operationKey, String correlationId) {
        String token = serviceToken();
        try {
            var request = restClient.get()
                    .uri("/internal/ledger/operations/{operationKey}", operationKey)
                    .header("X-Correlation-Id", correlationId == null ? "" : correlationId);
            if (token != null && !token.isBlank()) {
                request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            }
            return request.retrieve().body(PostedJournal.class);
        } catch (HttpClientErrorException.NotFound ex) {
            return null;
        } catch (RestClientException ex) {
            throw new LedgerOutcomeUnknownException("Ledger reconciliation lookup failed", ex);
        }
    }

    private String serviceToken() {
        OAuth2AuthorizedClientManager manager = clientManagerProvider.getIfAvailable();
        if (manager == null) return null;
        OAuth2AuthorizedClient client = manager.authorize(
                OAuth2AuthorizeRequest.withClientRegistrationId("ledger-service")
                        .principal("cash-service")
                        .build());
        return client != null && client.getAccessToken() != null
                ? client.getAccessToken().getTokenValue()
                : null;
    }
}
