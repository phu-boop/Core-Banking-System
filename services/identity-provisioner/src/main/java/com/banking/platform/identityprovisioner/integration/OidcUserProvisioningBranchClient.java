package com.banking.platform.identityprovisioner.integration;

import com.banking.platform.identityprovisioner.application.ProvisioningException;
import com.banking.platform.identityprovisioner.application.port.out.UserProvisioningBranchClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Real Branch Service client for validating {@code branchId} during request creation.
 *
 * <p>Calls the service-to-service reference endpoint with client credentials
 * ({@code user-provisioning-branch}) carrying client role {@code branch-reference-reader}.
 */
@Component
@ConditionalOnProperty(
        prefix = "provisioner.user-provisioning",
        name = "branch-validation-enabled",
        havingValue = "true",
        matchIfMissing = false)
public class OidcUserProvisioningBranchClient implements UserProvisioningBranchClient {

    private static final Logger log =
            LoggerFactory.getLogger(OidcUserProvisioningBranchClient.class);

    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final RestClient restClient;

    public OidcUserProvisioningBranchClient(
            @Qualifier("userProvisioningBranchAuthorizedClientManager")
            OAuth2AuthorizedClientManager authorizedClientManager,
            @Qualifier("userProvisioningBranchRestClient") RestClient restClient) {
        this.authorizedClientManager = authorizedClientManager;
        this.restClient = restClient;
    }

    @Override
    public UUID validateBranch(UUID branchId, String correlationId) {
        String token = accessToken(correlationId);
        try {
            JsonNode reference = restClient.get()
                    .uri("/internal/v1/branches/{branchId}/reference", branchId)
                    .headers(headers -> {
                        headers.setBearerAuth(token);
                        if (correlationId != null) {
                            headers.set("X-Correlation-Id", correlationId);
                        }
                    })
                    .retrieve()
                    .body(JsonNode.class);
            if (reference == null) {
                throw branchUnavailable(null);
            }
            String status = reference.path("status").asText();
            if (!"ACTIVE".equals(status)) {
                throw new ProvisioningException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_BRANCH",
                        "Branch must exist and be ACTIVE: " + branchId);
            }
            return branchId;
        } catch (HttpClientErrorException.NotFound ex) {
            throw new ProvisioningException(
                    HttpStatus.UNPROCESSABLE_ENTITY, "BRANCH_NOT_FOUND",
                    "Branch was not found: " + branchId);
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == HttpStatus.BAD_REQUEST.value()
                    || ex.getStatusCode().value() == HttpStatus.UNPROCESSABLE_ENTITY.value()) {
                throw new ProvisioningException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_BRANCH",
                        "Branch reference was rejected");
            }
            log.warn("Branch Service reference rejected: status={} correlationId={}",
                    ex.getStatusCode().value(), correlationId);
            throw branchUnavailable(ex);
        } catch (RestClientResponseException ex) {
            log.warn("Branch Service reference returned HTTP error: status={} correlationId={}",
                    ex.getStatusCode().value(), correlationId);
            throw branchUnavailable(ex);
        } catch (RestClientException ex) {
            log.warn("Branch Service reference failed: correlationId={}", correlationId, ex);
            throw branchUnavailable(ex);
        }
    }

    private String accessToken(String correlationId) {
        try {
            var client = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("user-provisioning-branch")
                            .principal("identity-provisioner")
                            .build());
            if (client == null || client.getAccessToken() == null
                    || client.getAccessToken().getTokenValue().isBlank()) {
                throw branchUnavailable(null);
            }
            return client.getAccessToken().getTokenValue();
        } catch (OAuth2AuthorizationException ex) {
            log.warn("Branch Service OAuth2 authorization failed: errorCode={} correlationId={}",
                    ex.getError().getErrorCode(), correlationId);
            throw branchUnavailable(ex);
        }
    }

    private ProvisioningException branchUnavailable(Throwable cause) {
        return new ProvisioningException(
                HttpStatus.SERVICE_UNAVAILABLE, "BRANCH_SERVICE_UNAVAILABLE",
                cause == null
                        ? "Branch Service is unavailable"
                        : "Branch Service is unavailable: " + cause.getClass().getSimpleName());
    }
}
