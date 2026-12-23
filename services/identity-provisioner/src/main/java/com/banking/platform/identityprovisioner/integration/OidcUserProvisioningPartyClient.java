package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.ProvisioningException;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningPartyClient;
import com.banking.platform.identityprovisioner.domain.CreateUserProvisioningRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Real Party Service client for the user-provisioning workflow.
 *
 * <p>Authenticates with its own client-credentials registration
 * ({@code user-provisioning-party}) and calls:
 * <ul>
 *   <li>{@code POST /v1/customers} (authority {@code party:create}) to create a Party for
 *       {@code NEW_CUSTOMER};</li>
 *   <li>{@code GET /internal/v1/parties/{partyId}/reference} (client role
 *       {@code party-reference-reader}) to validate Party type/status.</li>
 * </ul>
 * Failures are mapped to {@code 503 PARTY_SERVICE_UNAVAILABLE}.
 */
@Component
@ConditionalOnProperty(
        prefix = "provisioner.user-provisioning",
        name = "party-client-enabled",
        havingValue = "true",
        matchIfMissing = false)
public class OidcUserProvisioningPartyClient implements UserProvisioningPartyClient {

    private static final Logger log =
            LoggerFactory.getLogger(OidcUserProvisioningPartyClient.class);

    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public OidcUserProvisioningPartyClient(
            @Qualifier("userProvisioningPartyAuthorizedClientManager")
            OAuth2AuthorizedClientManager authorizedClientManager,
            @Qualifier("userProvisioningPartyRestClient") RestClient restClient,
            ObjectMapper objectMapper) {
        this.authorizedClientManager = authorizedClientManager;
        this.restClient = restClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public UUID createParty(UUID requestId, UUID branchId,
                            CreateUserProvisioningRequest.PartyInfo partyInfo,
                            String correlationId) {
        String token = accessToken("party create", correlationId);
        ObjectNode body = objectMapper.createObjectNode();
        body.put("partyType", partyInfo.partyType());
        body.put("displayName", partyInfo.displayName());
        body.put("managingBranchId", branchId.toString());
        if (partyInfo.individualProfile() != null) {
            ObjectNode profile = body.putObject("individualProfile");
            putIfNotNull(profile, "firstName", partyInfo.individualProfile().firstName());
            putIfNotNull(profile, "lastName", partyInfo.individualProfile().lastName());
            putIfNotNull(profile, "dateOfBirth", partyInfo.individualProfile().dateOfBirth());
            putIfNotNull(profile, "nationalIdHash", partyInfo.individualProfile().nationalIdHash());
        }
        try {
            JsonNode response = restClient.post()
                    .uri("/v1/customers")
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(headers -> {
                        headers.setBearerAuth(token);
                        headers.set("Idempotency-Key", requestId.toString());
                        if (correlationId != null) {
                            headers.set("X-Correlation-ID", correlationId);
                        }
                    })
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            String partyId = response == null ? null : response.path("partyId").asText(null);
            if (partyId == null || partyId.isBlank()) {
                throw new ProvisioningException(
                        HttpStatus.SERVICE_UNAVAILABLE, "PARTY_RESPONSE_INVALID",
                        "Party service returned no partyId");
            }
            try {
                return UUID.fromString(partyId);
            } catch (IllegalArgumentException ex) {
                throw new ProvisioningException(
                        HttpStatus.SERVICE_UNAVAILABLE, "PARTY_RESPONSE_INVALID",
                        "Party service returned an invalid partyId");
            }
        } catch (HttpClientErrorException ex) {
            int status = ex.getStatusCode().value();
            if (status == HttpStatus.CONFLICT.value()) {
                throw new ProvisioningException(
                        HttpStatus.CONFLICT, "PARTY_CONFLICT",
                        "Party service reported an idempotency conflict");
            }
            if (status == HttpStatus.BAD_REQUEST.value()
                    || status == HttpStatus.UNPROCESSABLE_ENTITY.value()) {
                throw new ProvisioningException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_PARTY",
                        "Party service rejected the Party data");
            }
            log.warn("Party Service create rejected: status={} correlationId={}",
                    status, correlationId);
            throw partyUnavailable(ex);
        } catch (RestClientResponseException ex) {
            log.warn("Party Service create returned HTTP error: status={} correlationId={}",
                    ex.getStatusCode().value(), correlationId);
            throw partyUnavailable(ex);
        } catch (RestClientException ex) {
            log.warn("Party Service create failed: correlationId={}", correlationId, ex);
            throw partyUnavailable(ex);
        }
    }

    @Override
    public UUID validateParty(UUID partyId, String correlationId) {
        String token = accessToken("party reference", correlationId);
        try {
            JsonNode reference = restClient.get()
                    .uri("/internal/v1/parties/{partyId}/reference", partyId)
                    .headers(headers -> {
                        headers.setBearerAuth(token);
                        if (correlationId != null) {
                            headers.set("X-Correlation-ID", correlationId);
                        }
                    })
                    .retrieve()
                    .body(JsonNode.class);
            if (reference == null) {
                throw partyUnavailable(null);
            }
            String partyType = reference.path("partyType").asText();
            String status = reference.path("status").asText();
            if (!"INDIVIDUAL".equals(partyType) || !"ACTIVE".equals(status)) {
                throw new ProvisioningException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_PARTY",
                        "Party must exist, be INDIVIDUAL and ACTIVE");
            }
            return partyId;
        } catch (HttpClientErrorException.NotFound ex) {
            throw new ProvisioningException(
                    HttpStatus.UNPROCESSABLE_ENTITY, "PARTY_NOT_FOUND",
                    "Party was not found: " + partyId);
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == HttpStatus.BAD_REQUEST.value()
                    || ex.getStatusCode().value() == HttpStatus.UNPROCESSABLE_ENTITY.value()) {
                throw new ProvisioningException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_PARTY",
                        "Party reference was rejected");
            }
            log.warn("Party Service reference rejected: status={} correlationId={}",
                    ex.getStatusCode().value(), correlationId);
            throw partyUnavailable(ex);
        } catch (RestClientResponseException ex) {
            log.warn("Party Service reference returned HTTP error: status={} correlationId={}",
                    ex.getStatusCode().value(), correlationId);
            throw partyUnavailable(ex);
        } catch (RestClientException ex) {
            log.warn("Party Service reference failed: correlationId={}", correlationId, ex);
            throw partyUnavailable(ex);
        }
    }

    private String accessToken(String operation, String correlationId) {
        try {
            var client = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("user-provisioning-party")
                            .principal("identity-provisioner")
                            .build());
            if (client == null || client.getAccessToken() == null
                    || client.getAccessToken().getTokenValue().isBlank()) {
                throw partyUnavailable(null);
            }
            return client.getAccessToken().getTokenValue();
        } catch (OAuth2AuthorizationException ex) {
            log.warn("Party Service OAuth2 authorization failed for {}: errorCode={} correlationId={}",
                    operation, ex.getError().getErrorCode(), correlationId);
            throw partyUnavailable(ex);
        }
    }

    private ProvisioningException partyUnavailable(Throwable cause) {
        return new ProvisioningException(
                HttpStatus.SERVICE_UNAVAILABLE, "PARTY_SERVICE_UNAVAILABLE",
                cause == null
                        ? "Party Service is unavailable"
                        : "Party Service is unavailable: " + cause.getClass().getSimpleName());
    }

    private static void putIfNotNull(ObjectNode node, String field, String value) {
        if (value != null) {
            node.put(field, value);
        }
    }
}
