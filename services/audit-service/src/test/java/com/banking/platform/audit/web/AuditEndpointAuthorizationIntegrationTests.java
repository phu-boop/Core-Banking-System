package com.banking.platform.audit.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.banking.platform.audit.AuditServiceApplication;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
@SpringBootTest(classes = AuditServiceApplication.class)
@AutoConfigureMockMvc
class AuditEndpointAuthorizationIntegrationTests {
    private static final String ISSUER = "https://issuer.test/realms/banking";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("audit_auth_test");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("audit.security.issuer-uri", () -> ISSUER);
        registry.add("audit.security.jwk-set-uri", () -> ISSUER + "/certs");
        registry.add("audit.security.audience", () -> "audit-service");
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @BeforeEach
    void clear() {
        jdbc.update("DELETE FROM audit_schema.audit_records");
    }

    @Test
    void unauthenticatedSearchReturnsRfc9457Problem() throws Exception {
        mockMvc.perform(get("/v1/audit/records"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().exists(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void readPermissionIsRequiredAndGrantsAreHonored() throws Exception {
        stubJwt("auditor", List.of("audit:read"));
        mockMvc.perform(get("/v1/audit/records")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        stubJwt("writer-only", List.of("audit:write"));
        mockMvc.perform(get("/v1/audit/records")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void writePermissionIsRequiredAndRecordIsPersisted() throws Exception {
        String body = """
                {"eventId":"%s","actorId":"actor-1","channel":"INTERNET_BANKING",
                 "action":"TRANSFER_VIEW","resourceType":"Transfer","resourceId":"%s",
                 "organizationId":"org-1","result":"SUCCESS","correlationId":"corr-audit",
                 "occurredAt":"2026-01-01T00:00:00Z"}
                """.formatted(UUID.randomUUID(), UUID.randomUUID());

        stubJwt("reader-only", List.of("audit:read"));
        mockMvc.perform(post("/internal/audit/records")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isForbidden());

        stubJwt("writer", List.of("audit:write"));
        mockMvc.perform(post("/internal/audit/records")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("SUCCESS"));

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_schema.audit_records", Integer.class)).isEqualTo(1);
    }

    @Test
    void keycloakClientRolesGrantLeastPrivilegeReadAndBlankFiltersAreIgnored() throws Exception {
        stubJwtWithClientRoles("kc-writer", List.of("audit:write"));
        String body = """
                {"eventId":"%s","actorId":"actor-kc","channel":"ADMIN",
                 "action":"BRANCH_READ","resourceType":"Branch","resourceId":"br-1",
                 "branchId":"br-1","result":"SUCCESS","correlationId":"corr-kc",
                 "occurredAt":"2026-06-01T00:00:00Z"}
                """.formatted(UUID.randomUUID());
        mockMvc.perform(post("/internal/audit/records")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isOk());

        stubJwtWithClientRoles("kc-reader", List.of("audit:read"));
        mockMvc.perform(get("/v1/audit/records")
                        .param("actorId", "   ")
                        .param("resourceType", "")
                        .param("branchId", "br-1")
                        .param("limit", "999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].actorId").value("actor-kc"));

        mockMvc.perform(post("/internal/audit/records")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        stubJwtWithClientRoles("kc-none", List.of());
        mockMvc.perform(get("/v1/audit/records")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer test-token"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    private void stubJwtWithClientRoles(String subject, List<String> roles) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .issuer(ISSUER)
                .audience(List.of("audit-service"))
                .subject(subject)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claims(claims -> claims.put("resource_access",
                        Map.of("audit-service", Map.of("roles", roles))))
                .build();
        when(jwtDecoder.decode("test-token")).thenReturn(jwt);
    }

    private void stubJwt(String subject, List<String> permissions) {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .issuer(ISSUER)
                .audience(List.of("audit-service"))
                .subject(subject)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claims(claims -> claims.put("audit_permissions", permissions))
                .build();
        when(jwtDecoder.decode("test-token")).thenReturn(jwt);
    }
}
