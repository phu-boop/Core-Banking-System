package com.banking.platform.account.integration;

import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
@ConditionalOnProperty(
        prefix = "account.branch",
        name = "validation-enabled",
        havingValue = "true",
        matchIfMissing = false)
public class OidcBranchReferenceClient implements BranchReferenceClient {
    private static final Logger log = LoggerFactory.getLogger(OidcBranchReferenceClient.class);

    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final RestClient restClient;

    public OidcBranchReferenceClient(
            @Qualifier("branchAuthorizedClientManager")
            OAuth2AuthorizedClientManager authorizedClientManager,
            @Qualifier("branchServiceRestClient") RestClient restClient) {
        this.authorizedClientManager = authorizedClientManager;
        this.restClient = restClient;
    }

    @Override
    public Optional<BranchReference> findById(UUID branchId, String correlationId) {
        var client = authorize(correlationId);
        if (client == null || client.getAccessToken() == null) {
            log.error("Branch reference OAuth2 authorization returned no access token: correlationId={}",
                    correlationId);
            throw new BranchServiceUnavailableException("Branch OAuth2 authorization unavailable");
        }
        try {
            BranchReference response = restClient.get()
                    .uri("/internal/v1/branches/{branchId}/reference", branchId)
                    .headers(headers -> {
                        headers.setBearerAuth(client.getAccessToken().getTokenValue());
                        headers.set("X-Correlation-Id", correlationId);
                    })
                    .retrieve()
                    .body(BranchReference.class);
            if (response == null) {
                throw new BranchServiceUnavailableException("Branch Service returned empty response");
            }
            return Optional.of(response);
        } catch (HttpClientErrorException exception) {
            if (exception.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            log.warn("Branch Service rejected reference lookup: status={}, correlationId={}",
                    exception.getStatusCode().value(), correlationId);
            throw new BranchServiceUnavailableException(exception);
        } catch (RestClientResponseException exception) {
            log.error("Branch Service returned HTTP error: status={}, correlationId={}",
                    exception.getStatusCode().value(), correlationId);
            throw new BranchServiceUnavailableException(exception);
        } catch (RestClientException exception) {
            log.error("Branch reference request failed: exceptionType={}, correlationId={}",
                    exception.getClass().getSimpleName(), correlationId);
            throw new BranchServiceUnavailableException(exception);
        }
    }

    private OAuth2AuthorizedClient authorize(String correlationId) {
        try {
            return authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("branch-service")
                            .principal("account-service")
                            .build());
        } catch (OAuth2AuthorizationException exception) {
            log.error("Branch reference OAuth2 authorization failed: errorCode={}, correlationId={}",
                    exception.getError().getErrorCode(), correlationId);
            throw new BranchServiceUnavailableException(exception);
        }
    }
}
