package com.banking.platform.account.integration;

import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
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
public class OidcPartyReferenceClient implements PartyReferenceClient {
    private static final Logger log = LoggerFactory.getLogger(OidcPartyReferenceClient.class);

    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final RestClient restClient;

    public OidcPartyReferenceClient(
            @Qualifier("partyAuthorizedClientManager")
            OAuth2AuthorizedClientManager authorizedClientManager,
            @Qualifier("partyServiceRestClient") RestClient restClient) {
        this.authorizedClientManager = authorizedClientManager;
        this.restClient = restClient;
    }

    @Override
    public Optional<PartyReference> findById(UUID partyId, String correlationId) {
        var client = authorize(correlationId);
        if (client == null || client.getAccessToken() == null) {
            log.error("Party reference OAuth2 authorization returned no access token: correlationId={}",
                    correlationId);
            throw new PartyServiceUnavailableException(null);
        }

        log.debug("Party reference OAuth2 authorization succeeded: correlationId={}", correlationId);
        try {
            log.debug("Requesting Party reference: correlationId={}", correlationId);
            PartyReference response = restClient.get()
                    .uri("/internal/v1/parties/{partyId}/reference", partyId)
                    .headers(headers -> {
                        headers.setBearerAuth(client.getAccessToken().getTokenValue());
                        headers.set("X-Correlation-ID", correlationId);
                    })
                    .retrieve()
                    .body(PartyReference.class);
            if (response == null) {
                log.error("Party Service returned an empty reference response: correlationId={}", correlationId);
                throw new PartyServiceUnavailableException(null);
            }
            log.debug("Party reference lookup succeeded: correlationId={}", correlationId);
            return Optional.of(response);
        } catch (HttpClientErrorException exception) {
            if (exception.getStatusCode() == HttpStatus.NOT_FOUND) {
                log.debug("Party reference was not found: correlationId={}", correlationId);
                return Optional.empty();
            }
            log.warn("Party Service rejected reference lookup: status={}, correlationId={}",
                    exception.getStatusCode().value(), correlationId);
            throw new PartyServiceUnavailableException(exception);
        } catch (RestClientResponseException exception) {
            log.error("Party Service returned HTTP error: status={}, correlationId={}",
                    exception.getStatusCode().value(), correlationId);
            throw new PartyServiceUnavailableException(exception);
        } catch (RestClientException exception) {
            Throwable cause = exception.getCause();
            log.error("Party reference request failed: exceptionType={}, causeType={}, correlationId={}",
                    exception.getClass().getSimpleName(),
                    cause == null ? "none" : cause.getClass().getSimpleName(),
                    correlationId);
            throw new PartyServiceUnavailableException(exception);
        }
    }

    private OAuth2AuthorizedClient authorize(String correlationId) {
        try {
            return authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("party-service")
                            .principal("account-service")
                            .build());
        } catch (OAuth2AuthorizationException exception) {
            log.error("Party reference OAuth2 authorization failed: errorCode={}, correlationId={}",
                    exception.getError().getErrorCode(), correlationId);
            throw new PartyServiceUnavailableException(exception);
        }
    }
}
