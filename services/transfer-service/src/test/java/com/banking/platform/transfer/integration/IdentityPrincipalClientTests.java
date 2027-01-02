package com.banking.platform.transfer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.UUID;
import com.banking.platform.transfer.config.TransferIdentityClientProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withForbiddenRequest;

class IdentityPrincipalClientTests {
    private IdentityPrincipalClient client;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        RestTemplate restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        client = new IdentityPrincipalClient(
                restTemplate,
                new TransferIdentityClientProperties("https://identity.test", false),
                mock(OAuth2AuthorizedClientManager.class));
    }

    @Test
    void readsActiveIdentityPrincipalResponseWithoutStatusField() {
        UUID userId = UUID.randomUUID();
        UUID partyId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        server.expect(requestTo("https://identity.test/v1/identity/me"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer access-token"))
                .andRespond(withSuccess("""
                        {
                          "userId":"%s",
                          "partyId":"%s",
                          "grants":[
                            {
                              "permission":"transfer:submit",
                              "scopeType":"SELF",
                              "scopeId":"%s"
                            },
                            {
                              "permission":"account:read",
                              "scopeType":"ACCOUNT",
                              "scopeId":"%s"
                            },
                            {
                              "permission":"branch:read",
                              "scopeType":"BRANCH",
                              "scopeId":"%s"
                            }
                          ]
                        }
                        """.formatted(userId, partyId, partyId, accountId, branchId),
                        MediaType.APPLICATION_JSON));

        IdentityPrincipalClient.IdentityPrincipal principal =
                client.get("access-token");

        assertThat(principal.userId()).isEqualTo(userId);
        assertThat(principal.partyId()).isEqualTo(partyId);
        assertThat(principal.grants()).containsExactly(
                new IdentityPrincipalClient.IdentityPrincipal.Grant(
                        "transfer:submit", "SELF", partyId.toString()),
                new IdentityPrincipalClient.IdentityPrincipal.Grant(
                        "account:read", "ACCOUNT", accountId.toString()),
                new IdentityPrincipalClient.IdentityPrincipal.Grant(
                        "branch:read", "BRANCH", branchId.toString()));
        server.verify();
    }

    @Test
    void inactiveIdentityMappingIsDeniedInsteadOfTreatedAsEmptyGrants() {
        server.expect(requestTo("https://identity.test/v1/identity/me"))
                .andRespond(withForbiddenRequest());

        assertThatThrownBy(() -> client.get("access-token"))
                .isInstanceOf(AccessDeniedException.class);
        server.verify();
    }

    @Test
    void identityBaseUrlRequiresTlsExceptExplicitLocalHttp() {
        assertThat(new TransferIdentityClientProperties("http://localhost:8080/", true).baseUrl())
                .isEqualTo("http://localhost:8080");
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalStateException.class,
                () -> new TransferIdentityClientProperties("http://identity.example", true));
    }
}
