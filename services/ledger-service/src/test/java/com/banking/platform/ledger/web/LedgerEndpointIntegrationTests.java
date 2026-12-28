package com.banking.platform.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.banking.platform.ledger.LedgerServiceApplication;
import com.banking.platform.ledger.domain.EntrySide;
import com.banking.platform.ledger.domain.JournalEntryRequest;
import com.banking.platform.ledger.domain.JournalRequest;
import com.banking.platform.ledger.domain.JournalResponse;
import com.banking.platform.ledger.domain.ReversalRequest;
import com.banking.platform.ledger.domain.BalanceResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.mockito.Mockito.when;

@Testcontainers
@SpringBootTest(classes = LedgerServiceApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LedgerEndpointIntegrationTests {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("ledger_test");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("ledger.security.issuer-uri", () -> "http://issuer.test");
        registry.add("ledger.security.jwk-set-uri", () -> "http://issuer.test/jwks");
        registry.add("ledger.security.audience", () -> "ledger-service");
        registry.add("ledger.security.allow-http", () -> true);
    }

    @Autowired
    TestRestTemplate rest;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @org.junit.jupiter.api.BeforeEach
    void configureServiceTokens() {
        when(jwtDecoder.decode("transfer-writer-token"))
                .thenReturn(jwt("transfer-service", "ledger-journal-writer"));
        when(jwtDecoder.decode("ledger-reader-token"))
                .thenReturn(jwt("ledger-reader", "ledger-journal-reader"));
        when(jwtDecoder.decode("ledger-reverser-token"))
                .thenReturn(jwt("ledger-reverser", "ledger-journal-reverser"));
        when(jwtDecoder.decode("account-balance-reader-token"))
                .thenReturn(jwt("account-service", "ledger-balance-reader"));
    }

    @Test
    void postsReplayAndReversesJournal() {
        UUID transactionId = UUID.randomUUID();
        UUID debitAccount = UUID.randomUUID();
        UUID creditAccount = UUID.randomUUID();
        JournalRequest request = new JournalRequest(transactionId, "op-" + UUID.randomUUID(), "VND", List.of(
                new JournalEntryRequest(debitAccount, EntrySide.DEBIT, new BigDecimal("100.00")),
                new JournalEntryRequest(creditAccount, EntrySide.CREDIT, new BigDecimal("100.00"))));

        var posted = postAs("/internal/ledger/journals", request, JournalResponse.class,
                "transfer-writer-token");
        assertThat(posted.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID journalId = posted.getBody().journalId();

        var replay = postAs("/internal/ledger/journals", request, JournalResponse.class,
                "transfer-writer-token");
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(replay.getBody().journalId()).isEqualTo(journalId);

        var reversed = postAs(
                "/internal/ledger/journals/" + journalId + "/reversals",
                new ReversalRequest(UUID.randomUUID(), "CORRECTION", "reverse-" + UUID.randomUUID()),
                JournalResponse.class, "ledger-reverser-token");
        assertThat(reversed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getAs("/internal/ledger/journals/" + journalId,
                JournalResponse.class, "ledger-reader-token").getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(getAs("/internal/ledger/operations/" + request.operationKey(),
                JournalResponse.class, "ledger-reader-token").getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM ledger_schema.journal_entry WHERE journal_id IN (?, ?)",
                Integer.class, journalId, reversed.getBody().journalId())).isEqualTo(4);
    }

    @Test
    void balanceReadsPostedEntriesAndReturnsZeroWhenThereAreNone() {
        UUID accountId = UUID.randomUUID();
        JournalRequest request = new JournalRequest(
                UUID.randomUUID(), "balance-" + UUID.randomUUID(), "VND", List.of(
                new JournalEntryRequest(accountId, EntrySide.CREDIT, new BigDecimal("120.25")),
                new JournalEntryRequest(UUID.randomUUID(), EntrySide.DEBIT, new BigDecimal("120.25"))));
        var posted = postAs("/internal/ledger/journals", request, JournalResponse.class,
                "transfer-writer-token");
        assertThat(posted.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        var balance = getAs(
                "/internal/ledger/accounts/" + accountId + "/balance",
                BalanceResponse.class, "account-balance-reader-token");
        var emptyBalance = getAs(
                "/internal/ledger/accounts/" + UUID.randomUUID() + "/balance",
                BalanceResponse.class, "account-balance-reader-token");

        assertThat(balance.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(balance.getBody().accountId()).isEqualTo(accountId);
        assertThat(balance.getBody().currency()).isEqualTo("VND");
        assertThat(balance.getBody().balance()).isEqualByComparingTo("120.25");
        assertThat(balance.getBody().asOf()).isNotNull();
        assertThat(emptyBalance.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(emptyBalance.getBody().balance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void concurrentReplayPostsOneJournalAndOneSetOfEntries() throws Exception {
        String operationKey = "concurrent-" + UUID.randomUUID();
        JournalRequest request = new JournalRequest(
                UUID.randomUUID(), operationKey, "VND", List.of(
                new JournalEntryRequest(UUID.randomUUID(), EntrySide.DEBIT, new BigDecimal("100.00")),
                new JournalEntryRequest(UUID.randomUUID(), EntrySide.CREDIT, new BigDecimal("100.00"))));
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<org.springframework.http.ResponseEntity<JournalResponse>> submit = () -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent requests did not reach the start barrier");
                }
                return postAs("/internal/ledger/journals", request, JournalResponse.class,
                        "transfer-writer-token");
            };
            var first = executor.submit(submit);
            var second = executor.submit(submit);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            var firstResponse = first.get(10, TimeUnit.SECONDS);
            var secondResponse = second.get(10, TimeUnit.SECONDS);
            assertThat(firstResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(secondResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(firstResponse.getBody().journalId())
                    .isEqualTo(secondResponse.getBody().journalId());
        }

        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM ledger_schema.journal WHERE operation_key = ?",
                Integer.class, operationKey)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*)
                FROM ledger_schema.journal_entry e
                JOIN ledger_schema.journal j ON j.journal_id = e.journal_id
                WHERE j.operation_key = ?
                """, Integer.class, operationKey)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*)
                FROM ledger_schema.ledger_audit a
                JOIN ledger_schema.journal j ON j.journal_id::text = a.resource_id
                WHERE j.operation_key = ? AND a.action = 'POST_JOURNAL'
                """, Integer.class, operationKey)).isEqualTo(1);
    }

    @Test
    void insufficientFundsRejectsRetailDebitWithoutCreatingJournal() {
        UUID sourceAccount = UUID.randomUUID();
        UUID destinationAccount = UUID.randomUUID();

        var credit = postAs("/internal/ledger/journals",
                new JournalRequest(UUID.randomUUID(), "fund-" + UUID.randomUUID(), "VND", List.of(
                        new JournalEntryRequest(destinationAccount, EntrySide.CREDIT,
                                new BigDecimal("100.00")),
                        new JournalEntryRequest(UUID.randomUUID(), EntrySide.DEBIT,
                                new BigDecimal("100.00")))),
                JournalResponse.class, "transfer-writer-token");
        assertThat(credit.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        var insufficient = postAs("/internal/ledger/journals",
                new JournalRequest(UUID.randomUUID(), "retail-" + UUID.randomUUID(), "VND", List.of(
                        new JournalEntryRequest(sourceAccount, EntrySide.DEBIT,
                                new BigDecimal("101.00")),
                        new JournalEntryRequest(destinationAccount, EntrySide.CREDIT,
                                new BigDecimal("101.00"))),
                        true),
                JournalResponse.class, "transfer-writer-token");

        assertThat(insufficient.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM ledger_schema.journal WHERE operation_key LIKE 'retail-%'",
                Integer.class)).isZero();
    }

    @Test
    void attemptToPostAnUnbalancedJournalIsRejectedByTheDatabase() throws Exception {
        UUID journalId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        jdbcTemplate.update(
            "INSERT INTO ledger_schema.journal (journal_id, transaction_id, operation_key, status) VALUES (?, ?, ?, 'POSTED')",
            journalId, transactionId, "unbalanced-" + journalId);
        // Run unbalanced inserts in one explicit transaction and force constraint evaluation.
        try (java.sql.Connection conn = jdbcTemplate.getDataSource().getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (var ps1 = conn.prepareStatement(
                        "INSERT INTO ledger_schema.journal_entry (entry_id, journal_id, account_id, side, amount, currency) VALUES (?, ?, ?, 'DEBIT', 100.00, 'VND')")) {
                    ps1.setObject(1, UUID.randomUUID());
                    ps1.setObject(2, journalId);
                    ps1.setObject(3, UUID.randomUUID());
                    ps1.executeUpdate();
                }
                try (var ps2 = conn.prepareStatement(
                        "INSERT INTO ledger_schema.journal_entry (entry_id, journal_id, account_id, side, amount, currency) VALUES (?, ?, ?, 'CREDIT', 50.00, 'VND')")) {
                    ps2.setObject(1, UUID.randomUUID());
                    ps2.setObject(2, journalId);
                    ps2.setObject(3, UUID.randomUUID());
                    ps2.executeUpdate();
                }
                // Force deferred constraint evaluation before commit.
                try (var stmt = conn.createStatement()) {
                    stmt.execute("SET CONSTRAINTS ALL IMMEDIATE");
                }
                conn.commit();
                throw new AssertionError("Expected constraint violation but no exception was thrown");
            } catch (java.sql.SQLException expected) {
                conn.rollback();
                assertThat(expected.getMessage()).contains("Unbalanced journal");
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    @Test
    void deniesUnauthenticatedAndWrongRoleCallers() {
        UUID accountId = UUID.randomUUID();

        assertThat(rest.getForEntity(
                "/internal/ledger/accounts/" + accountId + "/balance", BalanceResponse.class)
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(getAs("/internal/ledger/accounts/" + accountId + "/balance",
                BalanceResponse.class, "transfer-writer-token").getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    private <T> ResponseEntity<T> postAs(
            String path, Object body, Class<T> responseType, String token) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, authorizedHeaders(token)), responseType);
    }

    private <T> ResponseEntity<T> getAs(String path, Class<T> responseType, String token) {
        return rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(authorizedHeaders(token)), responseType);
    }

    private HttpHeaders authorizedHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    private Jwt jwt(String subject, String... roles) {
        return Jwt.withTokenValue(subject + "-token")
                .header("alg", "none")
                .claim("sub", subject)
                .claim("iss", "http://issuer.test")
                .audience(List.of("ledger-service"))
                .claim("resource_access", Map.of(
                        "ledger-service", Map.of("roles", List.of(roles))))
                .build();
    }
}
