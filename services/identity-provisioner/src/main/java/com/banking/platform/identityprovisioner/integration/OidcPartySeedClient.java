package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.port.out.PartySeedClient;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
@ConditionalOnProperty(prefix = "provisioner.retail-seed", name = "enabled", havingValue = "true")
public class OidcPartySeedClient implements PartySeedClient {
    private static final String SEED_CODE = "DEMO-CUST-001";
    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final RestClient restClient;
    private static final Logger log =
            LoggerFactory.getLogger(OidcPartySeedClient.class);

    private final ObjectMapper objectMapper;

    public OidcPartySeedClient(
            OAuth2AuthorizedClientManager authorizedClientManager,
            @Qualifier("retailSeedPartyRestClient") RestClient restClient,
            ObjectMapper objectMapper) {
        this.authorizedClientManager = authorizedClientManager;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public PartySeedResult ensureParty(String idempotencyKey, String correlationId) {
        try {
            String accessToken = accessToken();
            PartySeedResponse response = restClient.post()
                    .uri("/internal/v1/parties/retail-seeds")
                    .headers(headers -> {
                        headers.setBearerAuth(accessToken);
                        headers.set("Idempotency-Key", idempotencyKey);
                        headers.set("X-Correlation-ID", correlationId);
                    })
                    .body(new PartySeedRequest(SEED_CODE))
                    .retrieve()
                    .body(PartySeedResponse.class);
            if (response == null || response.partyId() == null) {
                throw new SeedIntegrationException("PARTY_SERVICE_INVALID_RESPONSE", false);
            }
            return new PartySeedResult(
                    response.partyId(), response.partyType(), response.status());
        } catch (HttpClientErrorException exception) {
            log.error(
                    "Party Service returned HTTP {}. Response body: {}",
                    exception.getStatusCode().value(),
                    exception.getResponseBodyAsString());

            boolean conflict = exception.getStatusCode().value() == 409;

            throw new SeedIntegrationException(
                    conflict ? "PARTY_SEED_CONFLICT" : "PARTY_SEED_REJECTED",
                    conflict,
                    exception);

        } catch (OAuth2AuthorizationException exception) {
            log.error(
                    "Failed to obtain Party Seeder access token. OAuth error: {}",
                    exception.getError().getErrorCode(),
                    exception);

            throw new SeedIntegrationException(
                    "PARTY_SERVICE_UNAVAILABLE", false, exception);

        } catch (RestClientResponseException exception) {
            log.error(
                    "Party Service returned HTTP {}. Response body: {}",
                    exception.getStatusCode().value(),
                    exception.getResponseBodyAsString());

            throw new SeedIntegrationException(
                    "PARTY_SERVICE_UNAVAILABLE", false, exception);

        } catch (RestClientException exception) {
            log.error("Cannot communicate with Party Service", exception);

            throw new SeedIntegrationException(
                    "PARTY_SERVICE_UNAVAILABLE", false, exception);
        }
    }

    @Override
    public PartySeedResult inspectParty(UUID partyId, String correlationId) {
        try {
            String accessToken = accessToken();
            PartySeedResponse response = restClient.get()
                    .uri("/internal/v1/parties/{partyId}/reference", partyId)
                    .headers(headers -> {
                        headers.setBearerAuth(accessToken);
                        headers.set("X-Correlation-ID", correlationId);
                    })
                    .retrieve()
                    .body(PartySeedResponse.class);
            if (response == null || response.partyId() == null) {
                throw new SeedIntegrationException("PARTY_SERVICE_INVALID_RESPONSE", false);
            }
            return new PartySeedResult(
                    response.partyId(), response.partyType(), response.status());
        } catch (HttpClientErrorException exception) {
            log.error(
                    "Party Service reference lookup returned HTTP {}. Response body: {}",
                    exception.getStatusCode().value(),
                    exception.getResponseBodyAsString());
            throw new SeedIntegrationException(
                    exception.getStatusCode().value() == 404
                            ? "PARTY_REFERENCE_NOT_FOUND" : "PARTY_REFERENCE_REJECTED",
                    exception.getStatusCode().value() == 404,
                    exception);
        } catch (OAuth2AuthorizationException exception) {
            log.error(
                    "Failed to obtain Party Seeder access token. OAuth error: {}",
                    exception.getError().getErrorCode(),
                    exception);
            throw new SeedIntegrationException(
                    "PARTY_SERVICE_UNAVAILABLE", false, exception);
        } catch (RestClientResponseException exception) {
            log.error(
                    "Party Service reference lookup returned HTTP {}. Response body: {}",
                    exception.getStatusCode().value(),
                    exception.getResponseBodyAsString());
            throw new SeedIntegrationException(
                    "PARTY_SERVICE_UNAVAILABLE", false, exception);
        } catch (RestClientException exception) {
            log.error("Cannot communicate with Party Service", exception);
            throw new SeedIntegrationException(
                    "PARTY_SERVICE_UNAVAILABLE", false, exception);
        }
    }

    private String accessToken() {
        var client = authorizedClientManager.authorize(
                OAuth2AuthorizeRequest.withClientRegistrationId("seed-party")
                        .principal("identity-provisioner-retail-seed")
                        .build());
        if (client == null || client.getAccessToken() == null) {
            throw new SeedIntegrationException("PARTY_CLIENT_CREDENTIALS_UNAVAILABLE", false);
        }
        String accessToken = client.getAccessToken().getTokenValue();
        logTokenClaims(accessToken);
        return accessToken;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PartySeedResponse(UUID partyId, String partyType, String status) {}

    private void logTokenClaims(String accessToken) {
        try {
            String[] parts = accessToken.split("\\.");

            if (parts.length != 3) {
                log.warn("Party Seeder access token is not a JWT");
                return;
            }

            byte[] payload = Base64.getUrlDecoder().decode(parts[1]);

            JsonNode claims = objectMapper.readTree(
                    new String(payload, StandardCharsets.UTF_8));

            log.debug("========== PARTY SEEDER JWT ==========");
            log.debug("JWT issuer (iss): {}", claims.path("iss").asText());
            log.debug("JWT audience (aud): {}", claims.path("aud"));
            log.debug("JWT authorized party (azp): {}", claims.path("azp").asText());

            JsonNode roles = claims
                    .path("resource_access")
                    .path("party-service")
                    .path("roles");

            log.debug("Party Service roles: {}", roles);
            log.debug("======================================");

        } catch (Exception exception) {
            log.warn("Unable to decode Party Seeder JWT claims", exception);
        }
    }

    public record PartySeedRequest(String seedCode) {}
}
