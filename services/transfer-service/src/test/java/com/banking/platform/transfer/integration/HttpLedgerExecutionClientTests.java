package com.banking.platform.transfer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withForbiddenRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import com.banking.platform.transfer.config.TransferLedgerClientProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

class HttpLedgerExecutionClientTests {
    private MockRestServiceServer server;
    private HttpLedgerExecutionClient client;
    private OAuth2AuthorizedClientManager authorizedClientManager;

    @BeforeEach
    void setUp() {
        RestTemplate restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        authorizedClientManager = mock(OAuth2AuthorizedClientManager.class);
        OAuth2AuthorizedClient authorizedClient = mock(OAuth2AuthorizedClient.class);
        when(authorizedClientManager.authorize(any(OAuth2AuthorizeRequest.class)))
                .thenReturn(authorizedClient);
        when(authorizedClient.getAccessToken()).thenReturn(new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER, "ledger-access-token", Instant.now(),
                Instant.now().plusSeconds(300), Set.of()));
        client = new HttpLedgerExecutionClient(
                restTemplate, new TransferLedgerClientProperties("http://ledger.test", true),
                authorizedClientManager);
    }

    @Test
    void attachesServiceTokenToJournalPostAndOperationLookup() {
        UUID journalId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        String operationKey = "transfer-key";
        server.expect(requestTo("http://ledger.test/internal/ledger/journals"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer ledger-access-token"))
                .andRespond(withSuccess("""
                        {"journalId":"%s","status":"POSTED"}
                        """.formatted(journalId), MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://ledger.test/internal/ledger/operations/" + operationKey))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer ledger-access-token"))
                .andRespond(withSuccess("""
                        {"journalId":"%s","status":"POSTED"}
                        """.formatted(journalId), MediaType.APPLICATION_JSON));

        assertThat(client.postInternalJournal(
                transactionId, UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("25.00"), operationKey, "correlation"))
                .isEqualTo(journalId);
        assertThat(client.getByOperationKey(operationKey).journalId()).isEqualTo(journalId);
        server.verify();
    }

    @Test
    void treatsLedgerAuthorizationFailureAsAnUnavailableServiceOutcome() {
        server.expect(requestTo("http://ledger.test/internal/ledger/journals"))
                .andExpect(header("Authorization", "Bearer ledger-access-token"))
                .andRespond(withForbiddenRequest());

        assertThatThrownBy(() -> client.postInternalJournal(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("25.00"), "transfer-key", "correlation"))
                .isInstanceOf(ResourceAccessException.class)
                .hasMessageContaining("rejected the configured service identity");
        server.verify();
    }

    @Test
    void doesNotCallLedgerWithoutAServiceAccessToken() {
        when(authorizedClientManager.authorize(any(OAuth2AuthorizeRequest.class))).thenReturn(null);

        assertThatThrownBy(() -> client.postInternalJournal(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("25.00"), "transfer-key", "correlation"))
                .isInstanceOf(ResourceAccessException.class)
                .hasMessageContaining("Could not obtain a Ledger service access token");
        server.verify();
    }

    @Test
    void ledgerBaseUrlRequiresHttpsUnlessHttpIsExplicitlyEnabled() {
        assertThat(new TransferLedgerClientProperties("https://ledger.example/", false).baseUrl())
                .isEqualTo("https://ledger.example");
        assertThat(new TransferLedgerClientProperties("http://localhost:8086", true).baseUrl())
                .isEqualTo("http://localhost:8086");
        assertThatThrownBy(() ->
                new TransferLedgerClientProperties("http://ledger.example", false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must be HTTPS");
    }
}
