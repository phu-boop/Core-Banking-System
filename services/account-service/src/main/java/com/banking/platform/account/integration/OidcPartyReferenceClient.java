package com.banking.platform.account.integration;

import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class OidcPartyReferenceClient implements PartyReferenceClient {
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
    public Optional<PartyReference> findById(UUID partyId) {
        try {
            var request = OAuth2AuthorizeRequest.withClientRegistrationId("party-service")
                    .principal("account-service")
                    .build();
            var client = authorizedClientManager.authorize(request);
            if (client == null || client.getAccessToken() == null) {
                throw new PartyServiceUnavailableException(null);
            }
            PartyReference response = restClient.get()
                    .uri("/internal/v1/parties/{partyId}/reference", partyId)
                    .headers(headers -> headers.setBearerAuth(client.getAccessToken().getTokenValue()))
                    .retrieve()
                    .body(PartyReference.class);
            if (response == null) {
                throw new PartyServiceUnavailableException(null);
            }
            return Optional.of(response);
        } catch (HttpClientErrorException exception) {
            if (exception.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            throw new PartyServiceUnavailableException(exception);
        } catch (OAuth2AuthorizationException | RestClientException exception) {
            throw new PartyServiceUnavailableException(exception);
        }
    }
}
