package com.banking.platform.account.integration;

import java.math.BigDecimal;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpLedgerBalanceClient implements LedgerBalanceClient {
    private static final Logger log = LoggerFactory.getLogger(HttpLedgerBalanceClient.class);

    private final RestClient restClient;
    private final OAuth2AuthorizedClientManager authorizedClientManager;

    public HttpLedgerBalanceClient(
            @Qualifier("ledgerServiceRestClient") RestClient restClient,
            @Qualifier("ledgerAuthorizedClientManager")
                    OAuth2AuthorizedClientManager authorizedClientManager) {
        this.restClient = restClient;
        this.authorizedClientManager = authorizedClientManager;
    }

    @Override
    public LedgerBalance getBalance(UUID accountId, String correlationId) {
        try {
            LedgerBalance response = restClient.get()
                    .uri("/internal/ledger/accounts/{accountId}/balance", accountId)
                    .header("Authorization", "Bearer " + getAccessToken(correlationId))
                    .header("X-Correlation-ID", correlationId)
                    .retrieve()
                    .body(LedgerBalance.class);
            if (response == null
                    || !accountId.equals(response.accountId())
                    || response.currency() == null
                    || response.currency().isBlank()
                    || !isValidAmount(response.balance())
                    || response.asOf() == null) {
                log.error("Ledger returned an invalid balance response: correlationId={}", correlationId);
                throw new LedgerBalanceUnavailableException(null);
            }
            return response;
        } catch (RestClientException exception) {
            log.error("Ledger balance request failed: exceptionType={}, correlationId={}",
                    exception.getClass().getSimpleName(), correlationId);
            throw new LedgerBalanceUnavailableException(exception);
        }
    }

    private String getAccessToken(String correlationId) {
        try {
            OAuth2AuthorizedClient authorizedClient = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("ledger-service")
                            .principal("account-service")
                            .build());
            if (authorizedClient == null || authorizedClient.getAccessToken() == null) {
                log.error("Ledger service authentication returned no access token: correlationId={}",
                        correlationId);
                throw new LedgerBalanceUnavailableException(null);
            }
            return authorizedClient.getAccessToken().getTokenValue();
        } catch (OAuth2AuthorizationException exception) {
            log.error("Ledger service authentication failed: exceptionType={}, correlationId={}",
                    exception.getClass().getSimpleName(), correlationId);
            throw new LedgerBalanceUnavailableException(exception);
        }
    }

    private boolean isValidAmount(BigDecimal amount) {
        return amount != null && amount.scale() <= 2;
    }
}
