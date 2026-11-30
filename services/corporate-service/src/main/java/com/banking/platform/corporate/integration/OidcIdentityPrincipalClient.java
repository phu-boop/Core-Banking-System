package com.banking.platform.corporate.integration;

import com.banking.platform.corporate.domain.IdentityPrincipalReference;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class OidcIdentityPrincipalClient implements IdentityPrincipalClient {
    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final RestClient restClient;

    public OidcIdentityPrincipalClient(
            @Qualifier("identityAuthorizedClientManager") OAuth2AuthorizedClientManager identityAuthorizedClientManager,
            @Qualifier("identityServiceRestClient") RestClient identityServiceRestClient) {
        this.authorizedClientManager = identityAuthorizedClientManager;
        this.restClient = identityServiceRestClient;
    }

    @Override
    public Optional<IdentityPrincipalReference> resolve(String issuer, String subject) {
        if (issuer == null || issuer.isBlank() || subject == null || subject.isBlank()) {
            return Optional.empty();
        }
        return post("/internal/v1/principals:resolve",
                new PrincipalResolveRequest(issuer, subject));
    }

    @Override
    public Optional<IdentityPrincipalReference> findByUserId(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        try {
            IdentityPrincipalReference principal = restClient.get()
                    .uri("/internal/v1/principals/{userId}", userId)
                    .headers(headers -> headers.setBearerAuth(serviceToken()))
                    .retrieve()
                    .body(IdentityPrincipalReference.class);
            if (principal == null || !"ACTIVE".equals(principal.status())) {
                return Optional.empty();
            }
            return principal.userId().equals(userId)
                    ? Optional.of(principal)
                    : Optional.empty();
        } catch (HttpClientErrorException.NotFound | HttpClientErrorException.Forbidden exception) {
            return Optional.empty();
        } catch (OAuth2AuthorizationException | RestClientException exception) {
            throw new IdentityServiceUnavailableException(exception);
        }
    }

    private Optional<IdentityPrincipalReference> post(
            String path, PrincipalResolveRequest request) {
        try {
            IdentityPrincipalReference principal = restClient.post()
                    .uri(path)
                    .headers(headers -> headers.setBearerAuth(serviceToken()))
                    .body(request)
                    .retrieve()
                    .body(IdentityPrincipalReference.class);
            if (principal == null || !"ACTIVE".equals(principal.status())) {
                return Optional.empty();
            }
            return Optional.of(principal);
        } catch (HttpClientErrorException.NotFound | HttpClientErrorException.Forbidden exception) {
            return Optional.empty();
        } catch (OAuth2AuthorizationException | RestClientException exception) {
            throw new IdentityServiceUnavailableException(exception);
        }
    }

    private String serviceToken() {
        OAuth2AuthorizeRequest request = OAuth2AuthorizeRequest
                .withClientRegistrationId("identity-service")
                .principal("corporate-service")
                .build();
        OAuth2AuthorizedClient authorizedClient = authorizedClientManager.authorize(request);
        if (authorizedClient == null || authorizedClient.getAccessToken() == null) {
            throw new IdentityServiceUnavailableException();
        }
        return authorizedClient.getAccessToken().getTokenValue();
    }

    private record PrincipalResolveRequest(String issuer, String subject) {}

    public static class IdentityServiceUnavailableException extends RuntimeException {
        public IdentityServiceUnavailableException() {
            super("Identity service could not validate the principal");
        }

        public IdentityServiceUnavailableException(Throwable cause) {
            super("Identity service could not validate the principal", cause);
        }
    }
}
