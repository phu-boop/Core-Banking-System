package com.banking.platform.transfer.integration;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import com.banking.platform.transfer.config.TransferLedgerClientProperties;

@Component
public class HttpLedgerExecutionClient implements LedgerExecutionClient {
    private final RestTemplate restTemplate;
    private final String ledgerBaseUrl;
    private final OAuth2AuthorizedClientManager authorizedClientManager;

    public HttpLedgerExecutionClient(
            RestTemplate restTemplate,
            TransferLedgerClientProperties properties,
            @Qualifier("ledgerAuthorizedClientManager")
                    OAuth2AuthorizedClientManager authorizedClientManager) {
        this.restTemplate = restTemplate;
        this.ledgerBaseUrl = properties.baseUrl();
        this.authorizedClientManager = authorizedClientManager;
    }

    @Override
    public void verifyServiceIdentity() {
        accessToken();
    }

    @Override
    public UUID postInternalJournal(UUID transactionId, UUID sourceAccountId,
                                     UUID destinationAccountId, BigDecimal amount,
                                     String operationKey, String correlationId) {
        Map<String, Object> request = Map.of(
                "transactionId", transactionId,
                "operationKey", operationKey,
                "currency", "VND",
                "enforceSufficientFunds", true,
                "entries", List.of(
                        Map.of("accountId", sourceAccountId, "side", "DEBIT", "amount", amount),
                        Map.of("accountId", destinationAccountId, "side", "CREDIT", "amount", amount)));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(accessToken());
        headers.set("X-Correlation-Id", correlationId);
        LedgerJournalResponse response;
        try {
            response = restTemplate.postForObject(
                    ledgerBaseUrl + "/internal/ledger/journals",
                    new HttpEntity<>(request, headers),
                    LedgerJournalResponse.class);
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden exception) {
            throw new ServiceIdentityRejectedException(
                    "Ledger service rejected the configured service identity",
                    exception.getStatusCode().value());
        }
        if (response == null || response.journalId() == null) {
            throw new IllegalStateException("Ledger returned no journal");
        }
        return response.journalId();
    }

    @Override
    public UUID postInternalJournalWithFee(UUID transactionId, UUID sourceAccountId,
                                           UUID destinationAccountId, UUID feeGlAccountId,
                                           BigDecimal amount, BigDecimal feeAmount,
                                           String operationKey, String correlationId) {
        if (feeGlAccountId == null || feeAmount == null || feeAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return postInternalJournal(transactionId, sourceAccountId, destinationAccountId, amount, operationKey, correlationId);
        }
        BigDecimal totalDebit = amount.add(feeAmount);
        Map<String, Object> request = Map.of(
                "transactionId", transactionId,
                "operationKey", operationKey,
                "currency", "VND",
                "enforceSufficientFunds", true,
                "entries", List.of(
                        Map.of("accountId", sourceAccountId, "side", "DEBIT", "amount", totalDebit),
                        Map.of("accountId", destinationAccountId, "side", "CREDIT", "amount", amount),
                        Map.of("accountId", feeGlAccountId, "side", "CREDIT", "amount", feeAmount)));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(accessToken());
        headers.set("X-Correlation-Id", correlationId);
        LedgerJournalResponse response;
        try {
            response = restTemplate.postForObject(
                    ledgerBaseUrl + "/internal/ledger/journals",
                    new HttpEntity<>(request, headers),
                    LedgerJournalResponse.class);
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden exception) {
            throw new ServiceIdentityRejectedException(
                    "Ledger service rejected the configured service identity",
                    exception.getStatusCode().value());
        }
        if (response == null || response.journalId() == null) {
            throw new IllegalStateException("Ledger returned no journal");
        }
        return response.journalId();
    }

    @Override
    public LedgerOperationResponse getByOperationKey(String operationKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken());
        try {
            return restTemplate.exchange(
                    ledgerBaseUrl + "/internal/ledger/operations/" + operationKey,
                    HttpMethod.GET, new HttpEntity<>(headers), LedgerOperationResponse.class)
                    .getBody();
        } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden exception) {
            throw new ServiceIdentityRejectedException(
                    "Ledger service rejected the configured service identity",
                    exception.getStatusCode().value());
        }
    }

    private String accessToken() {
        try {
            OAuth2AuthorizedClient authorizedClient = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("ledger-service")
                            .principal("transfer-service")
                            .build());
            if (authorizedClient == null || authorizedClient.getAccessToken() == null) {
                throw new ServiceIdentityRejectedException(
                        "Could not obtain a Ledger service access token", 0);
            }
            return authorizedClient.getAccessToken().getTokenValue();
        } catch (OAuth2AuthorizationException exception) {
            throw new ServiceIdentityRejectedException(
                    "Could not obtain a Ledger service access token", 0);
        }
    }

    public record LedgerJournalResponse(UUID journalId, String status) {}
}
