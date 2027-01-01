package com.banking.platform.reporting.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import org.springframework.security.oauth2.jwt.JwtException;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(classes = com.banking.platform.reporting.ReportingServiceApplication.class)
@AutoConfigureMockMvc
class ReportingEndpointAuthorizationIntegrationTests {
    private static final String ISSUER = "https://issuer.test/realms/banking";
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("reporting_auth_test");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("reporting.security.issuer-uri", () -> ISSUER);
        registry.add("reporting.security.jwk-set-uri", () -> ISSUER + "/protocol/openid-connect/certs");
        registry.add("reporting.security.audience", () -> "reporting-service");
    }

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void unauthenticatedRequestReturnsRfc9457Problem() throws Exception {
        mockMvc.perform(get("/v1/reports/ACCOUNT")
                        .param("from", "2026-01-01T00:00:00Z")
                        .param("to", "2026-01-31T23:59:59Z"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().exists(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.type").exists());
    }

    @Test
    void missingReportPermissionIsForbidden() throws Exception {
        stubJwt("reporter", Map.of("report_permissions", List.of("report:transaction:read")),
                Map.of("organizations", List.of("org-1")));

        mockMvc.perform(get("/v1/reports/ACCOUNT")
                        .param("from", "2026-01-01T00:00:00Z")
                        .param("to", "2026-01-31T23:59:59Z")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void outOfScopeOrganizationIsForbidden() throws Exception {
        stubJwt("reporter", Map.of("report_permissions", List.of("report:account:read")),
                Map.of("organizations", List.of("other-org")));

        mockMvc.perform(get("/v1/reports/ACCOUNT")
                        .param("from", "2026-01-01T00:00:00Z")
                        .param("to", "2026-01-31T23:59:59Z")
                        .param("organizationId", "org-1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void authorizedReportQueryReturnsProjectionResponse() throws Exception {
        stubJwt("reporter", Map.of("report_permissions", List.of("report:account:read")),
                Map.of("organizations", List.of("org-1")));

        mockMvc.perform(get("/v1/reports/ACCOUNT")
                        .param("from", "2026-01-01T00:00:00Z")
                        .param("to", "2026-01-31T23:59:59Z")
                        .param("organizationId", "org-1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reportType").value("ACCOUNT"))
                .andExpect(jsonPath("$.rows").isArray())
                .andExpect(jsonPath("$.generatedAt").exists())
                .andExpect(jsonPath("$.sourceWatermark").exists());
    }

    @Test
    void oidcJwksUnavailableFailsClosedWithProblemJson() throws Exception {
        when(jwtDecoder.decode("unavailable-token"))
                .thenThrow(new JwtException("OIDC JWKS endpoint unreachable"));

        mockMvc.perform(get("/v1/reports/ACCOUNT")
                        .param("from", "2026-01-01T00:00:00Z")
                        .param("to", "2026-01-31T23:59:59Z")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer unavailable-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().exists(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void healthEndpointRemainsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @Test
    void keycloakClientRolesAllowAuthorizedReportAndBlankFiltersAreIgnored() throws Exception {
        stubJwt("kc-reporter",
                Map.of("resource_access", Map.of(
                        "reporting-service", Map.of("roles", List.of("report:operational:read")))),
                Map.of());

        mockMvc.perform(get("/v1/reports/OPERATIONAL")
                        .param("from", "2026-01-01T00:00:00Z")
                        .param("to", "2026-01-10T23:59:59Z")
                        .param("organizationId", "   ")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reportType").value("OPERATIONAL"))
                .andExpect(jsonPath("$.rows").isArray());

        mockMvc.perform(get("/v1/reports/AUDIT")
                        .param("from", "2026-01-01T00:00:00Z")
                        .param("to", "2026-01-10T23:59:59Z")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isForbidden());
    }

    private void stubJwt(String subject, Map<String, Object> claims, Map<String, Object> scopes) {
        Map<String, Object> allClaims = new java.util.HashMap<>(claims);
        allClaims.putAll(scopes);
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .issuer(ISSUER)
                .audience(List.of("reporting-service"))
                .subject(subject)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claims(existing -> existing.putAll(allClaims))
                .build();
        when(jwtDecoder.decode("test-token")).thenReturn(jwt);
    }
}
