package com.banking.platform.transfer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

class IdentityPrincipalClientTests {
    private IdentityPrincipalClient client;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        RestTemplate restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        client = new IdentityPrincipalClient(restTemplate, "http://identity.test");
    }

    @Test
    void readsActiveIdentityPrincipalResponseWithoutStatusField() {
        UUID userId = UUID.randomUUID();
        UUID partyId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        server.expect(requestTo("http://identity.test/v1/identity/me"))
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
}
