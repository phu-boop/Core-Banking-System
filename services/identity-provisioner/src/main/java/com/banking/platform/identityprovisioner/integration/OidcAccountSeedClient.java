
package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.port.out.AccountSeedClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
@ConditionalOnProperty(
        prefix = "provisioner.retail-seed",
        name = "enabled",
        havingValue = "true")
public class OidcAccountSeedClient implements AccountSeedClient {

    private static final Logger log =
            LoggerFactory.getLogger(OidcAccountSeedClient.class);

    private static final String SEED_CODE = "DEMO-CUST-001";
    private static final String ACCOUNT_NUMBER = "DEMO-ACC-CUST-001";
    private static final String SECONDARY_SEED_CODE = "DEMO-CUST-001-SECONDARY";
    private static final String SECONDARY_ACCOUNT_NUMBER = "DEMO-ACC-CUST-002";
    private static final String CLIENT_REGISTRATION_ID = "seed-account";
    private static final String PRINCIPAL = "identity-provisioner-retail-seed";
    private static final String ENDPOINT = "/internal/v1/accounts/retail-seeds";

    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final RestClient restClient;

    public OidcAccountSeedClient(
            @Qualifier("retailSeedAuthorizedClientManager")
            OAuth2AuthorizedClientManager authorizedClientManager,
            @Qualifier("retailSeedAccountRestClient") RestClient restClient) {
        this.authorizedClientManager = authorizedClientManager;
        this.restClient = restClient;
    }

    @Override
    public AccountSeedResult ensureAccount(
            java.util.UUID partyId,
            String idempotencyKey,
            String correlationId) {
        return ensureAccount(partyId, idempotencyKey, correlationId, SEED_CODE, ACCOUNT_NUMBER);
    }

    @Override
    public AccountSeedResult ensureSecondaryAccount(
            java.util.UUID partyId,
            String idempotencyKey,
            String correlationId) {
        return ensureAccount(
                partyId, idempotencyKey, correlationId,
                SECONDARY_SEED_CODE, SECONDARY_ACCOUNT_NUMBER);
    }

    private AccountSeedResult ensureAccount(
            java.util.UUID partyId,
            String idempotencyKey,
            String correlationId,
            String seedCode,
            String accountNumber) {
        log.info(
                "Retail account seed started: partyId={}, correlationId={}, idempotencyKey={}, seedCode={}",
                partyId, correlationId, idempotencyKey, seedCode);

        // STEP 1: Obtain OAuth2 Access Token
        var client = authorize();

        if (client == null || client.getAccessToken() == null) {
            log.error(
                    "Account seed OAuth2 authorization returned no access token: correlationId={}",
                    correlationId);

            throw new SeedIntegrationException(
                    "ACCOUNT_CLIENT_CREDENTIALS_UNAVAILABLE", false);
        }

        log.info(
                "Account seed OAuth2 authorization succeeded: registrationId={}, correlationId={}",
                CLIENT_REGISTRATION_ID, correlationId);

        // STEP 2: Send request to Account Service
        AccountSeedResult response;

        try {
            log.info(
                    "Sending account seed request: method=POST, endpoint={}, partyId={}, correlationId={}",
                    ENDPOINT, partyId, correlationId);

            response = restClient.post()
                    .uri(ENDPOINT)
                    .headers(headers -> {
                        headers.setBearerAuth(
                                client.getAccessToken().getTokenValue());
                        headers.set("Idempotency-Key", idempotencyKey);
                        headers.set("X-Correlation-ID", correlationId);
                    })
                    .body(new AccountSeedRequest(seedCode, partyId))
                    .retrieve()
                    .body(AccountSeedResult.class);

            log.info(
                    "Account seed HTTP request completed: responseReceived={}, correlationId={}",
                    response != null, correlationId);

        } catch (HttpClientErrorException exception) {
            boolean conflict = exception.getStatusCode().value() == 409;

            log.warn(
                    "Account Service rejected seed request: status={}, statusText={}, conflict={}, correlationId={}",
                    exception.getStatusCode().value(),
                    exception.getStatusText(),
                    conflict,
                    correlationId);

            throw new SeedIntegrationException(
                    conflict
                            ? "ACCOUNT_SEED_CONFLICT"
                            : "ACCOUNT_SEED_REJECTED",
                    conflict,
                    exception);

        } catch (RestClientResponseException exception) {
            log.error(
                    "Account Service returned HTTP error: status={}, statusText={}, correlationId={}",
                    exception.getStatusCode().value(),
                    exception.getStatusText(),
                    correlationId);

            throw new SeedIntegrationException(
                    "ACCOUNT_SERVICE_UNAVAILABLE", false, exception);

        } catch (ResourceAccessException exception) {
            log.error(
                    "Cannot connect to Account Service: exceptionType={}, correlationId={}",
                    exception.getClass().getSimpleName(),
                    correlationId,
                    exception);

            throw new SeedIntegrationException(
                    "ACCOUNT_SERVICE_UNAVAILABLE", false, exception);

        } catch (RestClientException exception) {
            log.error(
                    "Account Service REST client error: exceptionType={}, correlationId={}",
                    exception.getClass().getSimpleName(),
                    correlationId,
                    exception);

            throw new SeedIntegrationException(
                    "ACCOUNT_SERVICE_UNAVAILABLE", false, exception);
        }

        // STEP 3: Validate response
        if (response == null) {
            log.error(
                    "Account Service returned null response: correlationId={}",
                    correlationId);

            throw new SeedIntegrationException(
                    "ACCOUNT_SERVICE_INVALID_RESPONSE", false);
        }

        if (response.accountId() == null) {
            log.error("Account response validation failed: accountId is null, correlationId={}",
                    correlationId);
            throw new SeedIntegrationException(
                    "ACCOUNT_SERVICE_INVALID_RESPONSE", false);
        }

        if (!partyId.equals(response.partyId())) {
            log.error("Account response validation failed: partyId mismatch, correlationId={}",
                    correlationId);
            throw new SeedIntegrationException(
                    "ACCOUNT_SERVICE_INVALID_RESPONSE", false);
        }

        if (!accountNumber.equals(response.accountNumber())) {
            log.error("Account response validation failed: accountNumber mismatch, correlationId={}",
                    correlationId);
            throw new SeedIntegrationException(
                    "ACCOUNT_SERVICE_INVALID_RESPONSE", false);
        }

        if (!"PAYMENT".equals(response.accountType())) {
            log.error("Account response validation failed: accountType mismatch, correlationId={}",
                    correlationId);
            throw new SeedIntegrationException(
                    "ACCOUNT_SERVICE_INVALID_RESPONSE", false);
        }

        if (!"VND".equals(response.currency())) {
            log.error("Account response validation failed: currency mismatch, correlationId={}",
                    correlationId);
            throw new SeedIntegrationException(
                    "ACCOUNT_SERVICE_INVALID_RESPONSE", false);
        }

        if (!"ACTIVE".equals(response.status())) {
            log.error("Account response validation failed: status mismatch, correlationId={}",
                    correlationId);
            throw new SeedIntegrationException(
                    "ACCOUNT_SERVICE_INVALID_RESPONSE", false);
        }

        log.info(
                "Retail account seed succeeded: accountId={}, partyId={}, accountType={}, currency={}, status={}, correlationId={}",
                response.accountId(),
                response.partyId(),
                response.accountType(),
                response.currency(),
                response.status(),
                correlationId);

        return response;
    }

    private org.springframework.security.oauth2.client.OAuth2AuthorizedClient authorize() {
        try {
            return authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest
                            .withClientRegistrationId(CLIENT_REGISTRATION_ID)
                            .principal(PRINCIPAL)
                            .build());

        } catch (OAuth2AuthorizationException exception) {
            log.error(
                    "Account seed OAuth2 authorization failed: errorCode={}, description={}, correlationId will be available in outer flow",
                    exception.getError().getErrorCode(),
                    exception.getError().getDescription());

            throw new SeedIntegrationException(
                    "ACCOUNT_CLIENT_CREDENTIALS_UNAVAILABLE", false, exception);
        }
    }

    public record AccountSeedRequest(
            String seedCode,
            java.util.UUID partyId) {}
}
