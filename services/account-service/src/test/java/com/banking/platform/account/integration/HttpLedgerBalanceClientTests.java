package com.banking.platform.account.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class HttpLedgerBalanceClientTests {
    private MockRestServiceServer server;
    private HttpLedgerBalanceClient client;
    private OAuth2AuthorizedClientManager authorizedClientManager;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://ledger.test");
        server = MockRestServiceServer.bindTo(builder).build();
        authorizedClientManager = mock(OAuth2AuthorizedClientManager.class);
        OAuth2AuthorizedClient authorizedClient = mock(OAuth2AuthorizedClient.class);
        when(authorizedClientManager.authorize(any(OAuth2AuthorizeRequest.class)))
                .thenReturn(authorizedClient);
        when(authorizedClient.getAccessToken()).thenReturn(new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER, "ledger-access-token", Instant.now(),
                Instant.now().plusSeconds(300), Set.of()));
        client = new HttpLedgerBalanceClient(builder.build(), authorizedClientManager);
    }

    @Test
    void readsAndValidatesTheLedgerBalanceContract() {
        UUID accountId = UUID.randomUUID();
        server.expect(requestTo("http://ledger.test/internal/ledger/accounts/" + accountId + "/balance"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer ledger-access-token"))
                .andRespond(withSuccess("""
                        {
                          "accountId": "%s",
                          "currency": "VND",
                          "balance": 0.00,
                          "asOf": "2026-12-21T12:00:00Z"
                        }
                        """.formatted(accountId), MediaType.APPLICATION_JSON));

        LedgerBalance balance = client.getBalance(accountId, "balance-test");

        assertThat(balance.accountId()).isEqualTo(accountId);
        assertThat(balance.currency()).isEqualTo("VND");
        assertThat(balance.balance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(balance.asOf()).isEqualTo(OffsetDateTime.parse("2026-12-21T12:00:00Z"));
        server.verify();
    }

    @Test
    void rejectsMalformedOrMismatchedUpstreamBalance() {
        UUID accountId = UUID.randomUUID();
        server.expect(requestTo("http://ledger.test/internal/ledger/accounts/" + accountId + "/balance"))
                .andRespond(withSuccess("""
                        {
                          "accountId": "%s",
                          "currency": "VND",
                          "balance": 12.345,
                          "asOf": "2026-12-21T12:00:00Z"
                        }
                        """.formatted(UUID.randomUUID()), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.getBalance(accountId, "balance-test"))
                .isInstanceOf(LedgerBalanceClient.LedgerBalanceUnavailableException.class);
        server.verify();
    }

    @Test
    void mapsLedgerServerFailuresToAnExplicitUnavailableError() {
        UUID accountId = UUID.randomUUID();
        server.expect(requestTo("http://ledger.test/internal/ledger/accounts/" + accountId + "/balance"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withServerError());

        assertThatThrownBy(() -> client.getBalance(accountId, "balance-test"))
                .isInstanceOf(LedgerBalanceClient.LedgerBalanceUnavailableException.class);
        server.verify();
    }

    @Test
    void doesNotCallLedgerWithoutAServiceAccessToken() {
        UUID accountId = UUID.randomUUID();
        when(authorizedClientManager.authorize(any(OAuth2AuthorizeRequest.class))).thenReturn(null);

        assertThatThrownBy(() -> client.getBalance(accountId, "balance-test"))
                .isInstanceOf(LedgerBalanceClient.LedgerBalanceUnavailableException.class);
        server.verify();
    }
}
