package com.banking.platform.identityprovisioner.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.banking.platform.identityprovisioner.application.port.out.PartySeedClient.PartySeedResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class OidcPartySeedClientTests {
    private static final UUID PARTY_ID = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

    @Test
    void acceptsPartyResponseWithAdditionalPartyResponseFields() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://party.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://party.test/internal/v1/parties/retail-seeds"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer " + accessTokenValue()))
                .andRespond(withSuccess("""
                        {
                          "partyId": "123e4567-e89b-12d3-a456-426614174000",
                          "partyType": "INDIVIDUAL",
                          "status": "ACTIVE",
                          "displayName": "Demo Customer 01",
                          "managingBranchId": null,
                          "version": 0,
                          "createdAt": "2026-12-05T00:00:00Z",
                          "updatedAt": "2026-12-05T00:00:00Z"
                        }
                        """, MediaType.APPLICATION_JSON));

        OAuth2AuthorizedClientManager authorizedClientManager =
                mock(OAuth2AuthorizedClientManager.class);
        when(authorizedClientManager.authorize(any(OAuth2AuthorizeRequest.class)))
                .thenReturn(authorizedClient());
        OidcPartySeedClient client = new OidcPartySeedClient(
                authorizedClientManager, builder.build(), new ObjectMapper());

        PartySeedResult result = client.ensureParty("seed-key", "correlation-id");

        assertThat(result).isEqualTo(new PartySeedResult(PARTY_ID, "INDIVIDUAL", "ACTIVE"));
        server.verify();
    }

    @Test
    void inspectsPartyByStoredIdWithoutCallingTheSeedCreateEndpoint() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://party.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(
                        "http://party.test/internal/v1/parties/" + PARTY_ID + "/reference"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer " + accessTokenValue()))
                .andExpect(header("X-Correlation-ID", "correlation-id"))
                .andRespond(withSuccess("""
                        {
                          "partyId": "123e4567-e89b-12d3-a456-426614174000",
                          "partyType": "INDIVIDUAL",
                          "status": "ACTIVE"
                        }
                        """, MediaType.APPLICATION_JSON));

        OAuth2AuthorizedClientManager authorizedClientManager =
                mock(OAuth2AuthorizedClientManager.class);
        when(authorizedClientManager.authorize(any(OAuth2AuthorizeRequest.class)))
                .thenReturn(authorizedClient());
        OidcPartySeedClient client = new OidcPartySeedClient(
                authorizedClientManager, builder.build(), new ObjectMapper());

        PartySeedResult result = client.inspectParty(PARTY_ID, "correlation-id");

        assertThat(result).isEqualTo(new PartySeedResult(PARTY_ID, "INDIVIDUAL", "ACTIVE"));
        server.verify();
    }

    private static OAuth2AuthorizedClient authorizedClient() {
        ClientRegistration registration = ClientRegistration.withRegistrationId("seed-party")
                .clientId("identity-provisioner-party-seeder")
                .clientSecret("test-secret")
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .tokenUri("http://keycloak.test/token")
                .build();
        return new OAuth2AuthorizedClient(
                registration,
                "identity-provisioner-retail-seed",
                new OAuth2AccessToken(
                        OAuth2AccessToken.TokenType.BEARER,
                        accessTokenValue(),
                        Instant.now().minusSeconds(1),
                        Instant.now().plusSeconds(60)));
    }

    private static String accessTokenValue() {
        String claims = """
                {"iss":"http://keycloak.test/realms/core-banking",
                 "aud":["party-service"],
                 "resource_access":{"party-service":{"roles":["party-customer-seed-create"]}}}
                """;
        String encodedClaims = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(claims.getBytes(StandardCharsets.UTF_8));
        return "e30." + encodedClaims + ".signature";
    }
}
