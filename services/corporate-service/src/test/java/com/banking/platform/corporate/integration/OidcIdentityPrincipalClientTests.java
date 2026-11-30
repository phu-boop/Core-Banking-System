package com.banking.platform.corporate.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class OidcIdentityPrincipalClientTests {
    @Test
    void resolvesCanonicalPrincipalWithIdentityServiceClientCredentials() {
        UUID userId = UUID.randomUUID();
        OAuth2AuthorizedClientManager manager = mock(OAuth2AuthorizedClientManager.class);
        OAuth2AuthorizedClient authorizedClient = mock(OAuth2AuthorizedClient.class);
        when(manager.authorize(argThat(request ->
                "identity-service".equals(request.getClientRegistrationId())
                        && "corporate-service".equals(request.getPrincipal().getName()))))
                .thenReturn(authorizedClient);
        when(authorizedClient.getAccessToken()).thenReturn(new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "identity-service-token",
                Instant.now().minusSeconds(10),
                Instant.now().plusSeconds(300)));

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://identity.example/internal/v1/principals/" + userId))
                .andExpect(header("Authorization", "Bearer identity-service-token"))
                .andRespond(withSuccess("""
                        {"userId":"%s","status":"ACTIVE"}
                        """.formatted(userId), MediaType.APPLICATION_JSON));

        var client = new OidcIdentityPrincipalClient(manager,
                builder.baseUrl("https://identity.example").build());
        var principal = client.findByUserId(userId).orElseThrow();

        assertThat(principal.userId()).isEqualTo(userId);
        assertThat(principal.status()).isEqualTo("ACTIVE");
        server.verify();
        verify(manager).authorize(argThat((OAuth2AuthorizeRequest request) ->
                "identity-service".equals(request.getClientRegistrationId())));
    }
}
