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

@Component
public class IdentityPrincipalClient {
    private final RestTemplate restTemplate;
    private final String identityBaseUrl;

    public IdentityPrincipalClient(RestTemplate restTemplate, TransferIdentityClientProperties properties) {
        this.restTemplate = restTemplate;
        this.identityBaseUrl = properties.baseUrl();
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

    public record IdentityPrincipal(
            UUID userId,
            UUID partyId,
            java.util.List<Grant> grants) {
        public record Grant(String permission, String scopeType, String scopeId) {
        }
    }
}
