package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.port.out.PartySeedClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatusCode;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@ConditionalOnProperty(prefix = "provisioner.retail-seed", name = "enabled", havingValue = "true")
public class OidcPartySeedClient implements PartySeedClient {
    private static final String SEED_CODE = "DEMO-CUST-001";
    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final RestClient restClient;

    public OidcPartySeedClient(
            OAuth2AuthorizedClientManager authorizedClientManager,
            @Qualifier("retailSeedPartyRestClient") RestClient restClient) {
        this.authorizedClientManager = authorizedClientManager;
        this.restClient = restClient;
    }

    @Override
    public PartySeedResult ensureParty(String idempotencyKey, String correlationId) {
        try {
            var client = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("seed-party")
                            .principal("identity-provisioner-retail-seed")
                            .build());
            if (client == null || client.getAccessToken() == null) {
                throw new SeedIntegrationException("PARTY_CLIENT_CREDENTIALS_UNAVAILABLE", false);
            }
            PartySeedResult response = restClient.post()
                    .uri("/internal/v1/parties/retail-seeds")
                    .headers(headers -> {
                        headers.setBearerAuth(client.getAccessToken().getTokenValue());
                        headers.set("Idempotency-Key", idempotencyKey);
                        headers.set("X-Correlation-ID", correlationId);
                    })
                    .body(new PartySeedRequest(SEED_CODE))
                    .retrieve()
                    .body(PartySeedResult.class);
            if (response == null || response.partyId() == null) {
                throw new SeedIntegrationException("PARTY_SERVICE_INVALID_RESPONSE", false);
            }
            return response;
        } catch (HttpClientErrorException exception) {
            boolean conflict = exception.getStatusCode().value() == 409;
            throw new SeedIntegrationException(
                    conflict ? "PARTY_SEED_CONFLICT" : "PARTY_SEED_REJECTED", conflict, exception);
        } catch (OAuth2AuthorizationException | RestClientException exception) {
            throw new SeedIntegrationException("PARTY_SERVICE_UNAVAILABLE", false, exception);
        }
    }

    public record PartySeedRequest(String seedCode) {}
}
