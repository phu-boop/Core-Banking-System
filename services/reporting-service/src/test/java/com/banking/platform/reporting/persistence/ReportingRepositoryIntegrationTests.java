package com.banking.platform.reporting.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.banking.platform.reporting.application.port.out.ReportingRepository;
import com.banking.platform.reporting.domain.ExportRequest;
import com.banking.platform.reporting.domain.ReportRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(classes = com.banking.platform.reporting.ReportingServiceApplication.class)
class ReportingRepositoryIntegrationTests {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("reporting_test");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("reporting.security.issuer-uri", () -> "https://issuer.test/realms/banking");
        registry.add("reporting.security.jwk-set-uri",
                () -> "https://issuer.test/realms/banking/protocol/openid-connect/certs");
        registry.add("reporting.security.audience", () -> "reporting-service");
    }

    @Autowired
    ReportingRepository repository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    org.springframework.security.oauth2.jwt.JwtDecoder jwtDecoder;

    private Instant from;
    private Instant to;

    @BeforeEach
    void clearAndSeed() throws Exception {
        from = Instant.parse("2026-01-01T00:00:00Z");
        to = Instant.parse("2026-01-31T23:59:59Z");
        jdbc.update("DELETE FROM reporting_schema.report_projections");
        jdbc.update("DELETE FROM reporting_schema.export_jobs");
        jdbc.update("DELETE FROM reporting_schema.processed_events");
        insertProjection("ACCOUNT", "org-1", "acct-1", "branch-1", "INTERNET_BANKING",
                Instant.parse("2026-01-10T10:00:00Z"), Map.of("balance", "100.00"));
        insertProjection("ACCOUNT", "org-1", "acct-2", "branch-1", "INTERNET_BANKING",
                Instant.parse("2026-01-15T10:00:00Z"), Map.of("balance", "250.00"));
        insertProjection("ACCOUNT", "org-2", "acct-3", "branch-2", "TELLER_PORTAL",
                Instant.parse("2026-01-20T10:00:00Z"), Map.of("balance", "999.00"));
        insertProjection("TRANSACTION", "org-1", "acct-1", "branch-1", "INTERNET_BANKING",
                Instant.parse("2026-01-12T10:00:00Z"), Map.of("amount", "50.00"));
    }

    @Test
    void findsProjectionRowsWithScopeAndPaginationAndWatermark() {
        ReportRequest scoped = new ReportRequest("org-1", null, "branch-1", "INTERNET_BANKING",
                from, to, 1, 1);

        var firstPage = repository.findRows("ACCOUNT", scoped);
        var watermark = repository.findSourceWatermark("ACCOUNT", scoped);

        assertThat(firstPage).hasSize(1);
        assertThat(firstPage.getFirst()).isEqualTo(Map.of("balance", "250.00"));
        assertThat(watermark).contains(Instant.parse("2026-01-15T10:00:00Z"));
        assertThat(repository.findRows("ACCOUNT",
                new ReportRequest("org-1", null, "branch-1", "INTERNET_BANKING", from, to, 2, 1)))
                .containsExactly(Map.of("balance", "100.00"));
        assertThat(repository.findRows("ACCOUNT",
                new ReportRequest("org-2", null, null, null, from, to, 1, 100)))
                .containsExactly(Map.of("balance", "999.00"));
        assertThat(repository.findSourceWatermark("AUDIT", scoped)).isEmpty();
    }

    @Test
    void insertsExportJobOncePerExportKey() {
        ExportRequest request = new ExportRequest("export-" + UUID.randomUUID(),
                "org-1", "acct-1", "branch-1", "INTERNET_BANKING",
                from, to, "CSV");

        var inserted = repository.insertExport("ACCOUNT", request);
        var found = repository.findExportByKey(request.exportKey());

        assertThat(found).isPresent();
        assertThat(found.get().reportJobId()).isEqualTo(inserted.reportJobId());
        assertThat(found.get().status()).isEqualTo("ACCEPTED");
        assertThat(found.get().format()).isEqualTo("CSV");
        assertThat(repository.findExportByKey("missing-" + UUID.randomUUID())).isEmpty();
        assertThatThrownBy(() -> repository.insertExport("ACCOUNT", request))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void reportingSecurityConfigurationWiresAJwtDecoder() {
        assertThat(jwtDecoder).isNotNull();
        assertThat(jwtDecoder.getClass().getSimpleName()).isEqualTo("NimbusJwtDecoder");
    }

    @Test
    void listExportsReturnsNewestFirstScopedByReportType() {
        repository.insertExport("ACCOUNT", new ExportRequest(
                "exp-acc-1", "org-1", null, null, null, from, to, "CSV"));
        repository.insertExport("TRANSACTION", new ExportRequest(
                "exp-txn-1", "org-1", null, null, null, from, to, "JSON"));
        repository.insertExport("ACCOUNT", new ExportRequest(
                "exp-acc-2", "org-1", null, null, null, from, to, "CSV"));

        var accountJobs = repository.listExports("ACCOUNT", 10);
        assertThat(accountJobs).hasSize(2);
        assertThat(accountJobs.get(0).exportKey()).isEqualTo("exp-acc-2");
        assertThat(accountJobs.get(1).exportKey()).isEqualTo("exp-acc-1");
        assertThat(repository.listExports("TRANSACTION", 10)).hasSize(1);
    }

    @Test
    void processedEventsTableEnforcesConsumerScopedIdempotency() {
        String eventId = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO reporting_schema.processed_events (event_id, consumer_name, event_type)
                VALUES (?, ?, ?)
                """, eventId, "reporting-projection-v1", "AccountPosted");

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM reporting_schema.processed_events
                WHERE event_id = ? AND consumer_name = ?
                """, Integer.class, eventId, "reporting-projection-v1")).isEqualTo(1);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO reporting_schema.processed_events (event_id, consumer_name, event_type)
                VALUES (?, ?, ?)
                """, eventId, "reporting-projection-v1", "AccountPosted"))
                .isInstanceOf(DuplicateKeyException.class);
    }

    private void insertProjection(String reportType, String organizationId, String accountId,
                                  String branchId, String channel, Instant sourceAt,
                                  Map<String, Object> payload) throws Exception {
        jdbc.update("""
                INSERT INTO reporting_schema.report_projections
                (projection_id, report_type, row_key, organization_id, account_id,
                 branch_id, channel, source_at, payload)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                """, UUID.randomUUID(), reportType, accountId, organizationId, accountId,
                branchId, channel, java.sql.Timestamp.from(sourceAt),
                objectMapper.writeValueAsString(payload));
    }
}
