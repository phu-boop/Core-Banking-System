package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.port.out.AccountSeedClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@ConditionalOnProperty(prefix = "provisioner.retail-seed", name = "enabled", havingValue = "true")
public class OidcAccountSeedClient implements AccountSeedClient {
    private static final String SEED_CODE = "DEMO-CUST-001";
    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final RestClient restClient;

    public OidcAccountSeedClient(
            OAuth2AuthorizedClientManager authorizedClientManager,
            @Qualifier("retailSeedAccountRestClient") RestClient restClient) {
        this.authorizedClientManager = authorizedClientManager;
        this.restClient = restClient;
    }

    @Override
    public AccountSeedResult ensureAccount(
            java.util.UUID partyId, String idempotencyKey, String correlationId) {
        try {
            var client = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("seed-account")
                            .principal("identity-provisioner-retail-seed")
                            .build());
            if (client == null || client.getAccessToken() == null) {
                throw new SeedIntegrationException("ACCOUNT_CLIENT_CREDENTIALS_UNAVAILABLE", false);
            }
            AccountSeedResult response = restClient.post()
                    .uri("/internal/v1/accounts/retail-seeds")
                    .headers(headers -> {
                        headers.setBearerAuth(client.getAccessToken().getTokenValue());
                        headers.set("Idempotency-Key", idempotencyKey);
                        headers.set("X-Correlation-ID", correlationId);
                    })
                    .body(new AccountSeedRequest(SEED_CODE, partyId))
                    .retrieve()
                    .body(AccountSeedResult.class);
            if (response == null || response.accountId() == null
                    || !partyId.equals(response.partyId())
                    || !"DEMO-ACC-CUST-001".equals(response.accountNumber())
                    || !"PAYMENT".equals(response.accountType())
                    || !"VND".equals(response.currency())
                    || !"ACTIVE".equals(response.status())) {
                throw new SeedIntegrationException("ACCOUNT_SERVICE_INVALID_RESPONSE", false);
            }
            return response;
        } catch (HttpClientErrorException exception) {
            boolean conflict = exception.getStatusCode().value() == 409;
            throw new SeedIntegrationException(
                    conflict ? "ACCOUNT_SEED_CONFLICT" : "ACCOUNT_SEED_REJECTED", conflict, exception);
        } catch (OAuth2AuthorizationException | RestClientException exception) {
            throw new SeedIntegrationException("ACCOUNT_SERVICE_UNAVAILABLE", false, exception);
        }
    }

    public record AccountSeedRequest(String seedCode, java.util.UUID partyId) {}
}
