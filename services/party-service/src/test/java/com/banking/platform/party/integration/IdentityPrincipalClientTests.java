package com.banking.platform.party.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withForbiddenRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.banking.platform.party.config.PartyIdentityClientProperties;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class IdentityPrincipalClientTests {
    @Test
    void forwardsCallerTokenAndReturnsCurrentIdentityGrants() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://identity.example");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        UUID userId = UUID.randomUUID();
        UUID partyId = UUID.randomUUID();
        server.expect(requestTo("https://identity.example/v1/identity/me"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer user-token"))
                .andRespond(withSuccess("""
                        {
                          "userId": "%s",
                          "partyId": "%s",
                          "grants": [
                            {"permission":"party:read","scopeType":"SELF","scopeId":"%s"}
                          ]
                        }
                        """.formatted(userId, partyId, partyId), MediaType.APPLICATION_JSON));
        IdentityPrincipalClient client = new IdentityPrincipalClient(builder.build());

        IdentityPrincipal principal = client.currentPrincipal("user-token");

        assertThat(principal.userId()).isEqualTo(userId);
        assertThat(principal.partyId()).isEqualTo(partyId);
        assertThat(principal.grants()).containsExactly(
                new IdentityGrant("party:read", "SELF", partyId.toString()));
        server.verify();
    }

    @Test
    void inactiveIdentityMappingIsDenied() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://identity.example");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://identity.example/v1/identity/me"))
                .andRespond(withForbiddenRequest());
        IdentityPrincipalClient client = new IdentityPrincipalClient(builder.build());

        assertThatThrownBy(() -> client.currentPrincipal("user-token"))
                .isInstanceOf(AccessDeniedException.class);
        server.verify();
    }

    @Test
    void identityBaseUrlRequiresHttpsExceptExplicitLocalHttp() {
        assertThat(new PartyIdentityClientProperties("https://identity.example/", false).baseUrl())
                .isEqualTo("https://identity.example");
        assertThat(new PartyIdentityClientProperties("http://localhost:8080/", true).baseUrl())
                .isEqualTo("http://localhost:8080");
        assertThrows(IllegalStateException.class,
                () -> new PartyIdentityClientProperties("http://identity.example", true));
    }
}
