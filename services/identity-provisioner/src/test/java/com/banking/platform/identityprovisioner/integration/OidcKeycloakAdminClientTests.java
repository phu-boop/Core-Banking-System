package com.banking.platform.identityprovisioner.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import com.banking.platform.identityprovisioner.application.port.out.KeycloakAdminClient.KeycloakSeedUser;
import com.banking.platform.identityprovisioner.config.ProvisionerRetailSeedProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class OidcKeycloakAdminClientTests {
    private static final UUID PARTY_ID =
            UUID.fromString("a0af8908-2381-47a4-b18f-f01cfe21c968");
    private static final UUID KEYCLOAK_USER_ID =
            UUID.fromString("7b3b0eb6-27d7-4a0d-9e01-3c176f75e33c");
    private static final String USER_JSON = """
            {
              "id":"7b3b0eb6-27d7-4a0d-9e01-3c176f75e33c",
              "username":"demo-customer-01",
              "email":"demo-customer-01@example.test",
              "enabled":false,
              "attributes":{"seedCode":["DEMO-CUST-001"],"partyId":["a0af8908-2381-47a4-b18f-f01cfe21c968"]},
              "requiredActions":["UPDATE_PASSWORD"]
            }
            """;

    private final OAuth2AuthorizedClientManager authorizedClientManager =
            mock(OAuth2AuthorizedClientManager.class);
    private MockRestServiceServer server;
    private OidcKeycloakAdminClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8180");
        server = MockRestServiceServer.bindTo(builder).build();
        ClientRegistration registration = ClientRegistration.withRegistrationId("seed-keycloak-admin")
                .clientId("test-admin")
                .clientSecret("test-admin-secret")
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .tokenUri("http://localhost:8180/realms/core-banking/protocol/openid-connect/token")
                .build();
        OAuth2AccessToken accessToken = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "test-access-token",
                Instant.now(),
                Instant.now().plusSeconds(300));
        when(authorizedClientManager.authorize(any()))
                .thenReturn(new OAuth2AuthorizedClient(registration, "test-principal", accessToken));
        client = new OidcKeycloakAdminClient(
                authorizedClientManager,
                builder.build(),
                new ObjectMapper(),
                properties());
    }

    @Test
    void createsDisabledSeedWithTemporaryPasswordAndDoesNotResetOnReplay() {
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users?username=demo-customer-01&exact=true"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON).body("[]"));
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.requiredActions[0]").value("UPDATE_PASSWORD"))
                .andExpect(jsonPath("$.credentials[0].temporary").value(true))
                .andExpect(jsonPath("$.credentials[0].value").value("local-seed-password-123"))
                .andRespond(withStatus(HttpStatus.CREATED));
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users?username=demo-customer-01&exact=true"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON).body("[" + USER_JSON + "]"));
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users?username=demo-customer-01&exact=true"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON).body("[" + USER_JSON + "]"));

        KeycloakSeedUser created = client.ensureDisabledUser(PARTY_ID);
        KeycloakSeedUser replay = client.ensureDisabledUser(PARTY_ID);

        assertThat(created.keycloakUserId()).isEqualTo(KEYCLOAK_USER_ID);
        assertThat(created.enabled()).isFalse();
        assertThat(created.passwordUpdateRequired()).isTrue();
        assertThat(replay.keycloakUserId()).isEqualTo(KEYCLOAK_USER_ID);
        server.verify();
    }

    @Test
    void enablingPreservesTheRequiredPasswordAction() {
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users/" + KEYCLOAK_USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON).body(USER_JSON));
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users/" + KEYCLOAK_USER_ID))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.requiredActions[0]").value("UPDATE_PASSWORD"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        client.enableUser(KEYCLOAK_USER_ID);

        server.verify();
    }

    @Test
    void unauthorizedAdminLookupIsReportedAsUnavailable() {
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users?username=demo-customer-01&exact=true"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        SeedIntegrationException error = assertThrows(SeedIntegrationException.class,
                () -> client.ensureDisabledUser(PARTY_ID));

        assertThat(error.code()).isEqualTo("KEYCLOAK_ADMIN_UNAVAILABLE");
        assertThat(error.conflict()).isFalse();
        server.verify();
    }

    @Test
    void createConflictIsToleratedWhenConcurrentSeedBecomesVisible() {
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users?username=demo-customer-01&exact=true"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON).body("[]"));
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.CONFLICT));
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users?username=demo-customer-01&exact=true"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON).body("[" + USER_JSON + "]"));

        KeycloakSeedUser result = client.ensureDisabledUser(PARTY_ID);

        assertThat(result.keycloakUserId()).isEqualTo(KEYCLOAK_USER_ID);
        server.verify();
    }

    @Test
    void missingUserOnEnableIsReportedAsConflict() {
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users/" + KEYCLOAK_USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        SeedIntegrationException error = assertThrows(SeedIntegrationException.class,
                () -> client.enableUser(KEYCLOAK_USER_ID));

        assertThat(error.code()).isEqualTo("KEYCLOAK_USER_NOT_FOUND");
        assertThat(error.conflict()).isTrue();
        server.verify();
    }

    @Test
    void serverFailureOnEnableIsReportedAsUnavailable() {
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users/" + KEYCLOAK_USER_ID))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON).body(USER_JSON));
        server.expect(requestTo("http://localhost:8180/admin/realms/core-banking/users/" + KEYCLOAK_USER_ID))
                .andExpect(method(HttpMethod.PUT))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        SeedIntegrationException error = assertThrows(SeedIntegrationException.class,
                () -> client.enableUser(KEYCLOAK_USER_ID));

        assertThat(error.code()).isEqualTo("KEYCLOAK_USER_ENABLE_FAILED");
        assertThat(error.conflict()).isFalse();
        server.verify();
    }

    private static ProvisionerRetailSeedProperties properties() {
        return new ProvisionerRetailSeedProperties(
                true, "local", "core-banking",
                "http://localhost:8180/realms/core-banking",
                "http://localhost:8081", "http://localhost:8085",
                "http://localhost:8180", "local-seed-password-123",
                "party-seeder", "party-seeder-secret-123",
                "account-seeder", "account-seeder-secret-123",
                "keycloak-seeder", "keycloak-seeder-secret-123");
    }
}
