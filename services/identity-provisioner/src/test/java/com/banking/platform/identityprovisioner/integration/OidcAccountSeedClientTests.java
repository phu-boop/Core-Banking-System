package com.banking.platform.identityprovisioner.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import com.banking.platform.identityprovisioner.application.port.out.AccountSeedClient.AccountSeedResult;
import java.time.Instant;
import java.time.OffsetDateTime;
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

class OidcAccountSeedClientTests {
    private static final UUID ACCOUNT_ID =
            UUID.fromString("4338db63-0776-4da7-b612-583f31a69334");
    private static final UUID PARTY_ID =
            UUID.fromString("1c29a3c8-5d8d-494d-aee2-7e365b713789");
    private static final UUID SECONDARY_ACCOUNT_ID =
            UUID.fromString("8aa2afce-1836-4792-97ae-f7ff29524f36");
    private static final String IDEMPOTENCY_KEY = "retail-seed:run-id:account";
    private static final String CORRELATION_ID = "retail-seed-test-correlation";
    private static final OffsetDateTime CREATED_AT =
            OffsetDateTime.parse("2026-12-07T04:29:23.102+07:00");
    private static final String ACCOUNT_RESPONSE = """
            {
              "accountId":"4338db63-0776-4da7-b612-583f31a69334",
              "accountNumber":"DEMO-ACC-CUST-001",
              "partyId":"1c29a3c8-5d8d-494d-aee2-7e365b713789",
              "accountType":"PAYMENT",
              "status":"ACTIVE",
              "currency":"VND",
              "createdAt":"2026-12-07T04:29:23.102+07:00",
              "updatedAt":"2026-12-07T04:29:23.102+07:00"
            }
            """;
    private static final String SECONDARY_ACCOUNT_RESPONSE = """
            {
              "accountId":"8aa2afce-1836-4792-97ae-f7ff29524f36",
              "accountNumber":"DEMO-ACC-CUST-002",
              "partyId":"1c29a3c8-5d8d-494d-aee2-7e365b713789",
              "accountType":"PAYMENT",
              "status":"ACTIVE",
              "currency":"VND",
              "createdAt":"2026-12-07T04:29:23.102+07:00",
              "updatedAt":"2026-12-07T04:29:23.102+07:00"
            }
            """;

    private final OAuth2AuthorizedClientManager authorizedClientManager =
            mock(OAuth2AuthorizedClientManager.class);
    private MockRestServiceServer server;
    private OidcAccountSeedClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8085");
        server = MockRestServiceServer.bindTo(builder).build();
        ClientRegistration registration = ClientRegistration.withRegistrationId("seed-account")
                .clientId("test-account-seeder")
                .clientSecret("test-account-seeder-secret")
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
        client = new OidcAccountSeedClient(authorizedClientManager, builder.build());
    }

    @Test
    void readsAccountServiceResponseIncludingOffsetTimestamps() {
        server.expect(requestTo("http://localhost:8085/internal/v1/accounts/retail-seeds"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Idempotency-Key", IDEMPOTENCY_KEY))
                .andExpect(header("X-Correlation-ID", CORRELATION_ID))
                .andExpect(jsonPath("$.seedCode").value("DEMO-CUST-001"))
                .andExpect(jsonPath("$.partyId").value(PARTY_ID.toString()))
                .andRespond(withStatus(HttpStatus.CREATED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(ACCOUNT_RESPONSE));

        AccountSeedResult result =
                client.ensureAccount(PARTY_ID, IDEMPOTENCY_KEY, CORRELATION_ID);

        assertThat(result.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(result.partyId()).isEqualTo(PARTY_ID);
        assertThat(result.accountNumber()).isEqualTo("DEMO-ACC-CUST-001");
        assertThat(result.accountType()).isEqualTo("PAYMENT");
        assertThat(result.currency()).isEqualTo("VND");
        assertThat(result.status()).isEqualTo("ACTIVE");
        assertThat(result.createdAt()).isEqualTo(CREATED_AT);
        assertThat(result.updatedAt()).isEqualTo(CREATED_AT);
        server.verify();
    }

    @Test
    void requestsOnlyTheFixedSecondaryAccountForTheProvidedParty() {
        server.expect(requestTo("http://localhost:8085/internal/v1/accounts/retail-seeds"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Idempotency-Key", "retail-seed:run-id:secondary-account"))
                .andExpect(header("X-Correlation-ID", CORRELATION_ID))
                .andExpect(jsonPath("$.seedCode").value("DEMO-CUST-001-SECONDARY"))
                .andExpect(jsonPath("$.partyId").value(PARTY_ID.toString()))
                .andRespond(withStatus(HttpStatus.CREATED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(SECONDARY_ACCOUNT_RESPONSE));

        AccountSeedResult result = client.ensureSecondaryAccount(
                PARTY_ID, "retail-seed:run-id:secondary-account", CORRELATION_ID);

        assertThat(result.accountId()).isEqualTo(SECONDARY_ACCOUNT_ID);
        assertThat(result.partyId()).isEqualTo(PARTY_ID);
        assertThat(result.accountNumber()).isEqualTo("DEMO-ACC-CUST-002");
        assertThat(result.accountType()).isEqualTo("PAYMENT");
        assertThat(result.currency()).isEqualTo("VND");
        assertThat(result.status()).isEqualTo("ACTIVE");
        server.verify();
    }
}
