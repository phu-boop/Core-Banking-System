package com.banking.platform.transfer.integration;

import java.util.UUID;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import com.banking.platform.transfer.config.TransferIdentityClientProperties;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;

@Component
public class IdentityPrincipalClient {
    private final RestTemplate restTemplate;
    private final String identityBaseUrl;
    private final OAuth2AuthorizedClientManager authorizedClientManager;

    public IdentityPrincipalClient(
            RestTemplate restTemplate,
            TransferIdentityClientProperties properties,
            OAuth2AuthorizedClientManager authorizedClientManager) {
        this.restTemplate = restTemplate;
        this.identityBaseUrl = properties.baseUrl();
        this.authorizedClientManager = authorizedClientManager;
    }

    public IdentityPrincipal get(String accessToken) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(accessToken);
            ResponseEntity<IdentityPrincipal> response = restTemplate.exchange(
                    identityBaseUrl + "/v1/identity/me",
                    HttpMethod.GET,
                    new HttpEntity<>(headers),
                    IdentityPrincipal.class);
            IdentityPrincipal principal = response.getBody();
            if (principal == null || principal.userId() == null || principal.grants() == null) {
                throw new IdentityServiceUnavailableException();
            }
            return principal;
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode() == HttpStatus.FORBIDDEN) {
                throw new AccessDeniedException("Identity mapping is not active");
            }
            throw new IdentityServiceUnavailableException(exception);
        } catch (RestClientException exception) {
            throw new IdentityServiceUnavailableException(exception);
        }
    }

    public UUID resolvePartyUserId(UUID partyId) {
        if (partyId == null) return null;
        try {
            OAuth2AuthorizedClient authorizedClient = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withClientRegistrationId("identity-service")
                            .principal("transfer-service")
                            .build());
            if (authorizedClient == null || authorizedClient.getAccessToken() == null) {
                throw new IdentityServiceUnavailableException();
            }
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(authorizedClient.getAccessToken().getTokenValue());
            ResponseEntity<PartyUserReference> response = restTemplate.exchange(
                    identityBaseUrl + "/internal/v1/principals/by-party/" + partyId,
                    HttpMethod.GET,
                    new HttpEntity<>(headers),
                    PartyUserReference.class);
            PartyUserReference reference = response.getBody();
            return reference == null ? null : reference.userId();
        } catch (RestClientException exception) {
            throw new IdentityServiceUnavailableException(exception);
        }
    }

    public record IdentityPrincipal(
            UUID userId,
            UUID partyId,
            java.util.List<Grant> grants) {
        public record Grant(String permission, String scopeType, String scopeId) {
        }
    }

    public record PartyUserReference(UUID userId, String status) {}
}
