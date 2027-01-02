package com.banking.platform.transfer.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.banking.platform.transfer.application.port.out.RetailTransferRepository;
import com.banking.platform.transfer.application.port.out.TransferRepository;
import com.banking.platform.transfer.application.port.out.ScheduledTransferRepository;
import com.banking.platform.transfer.application.port.out.ScheduledTransferRepository.ScheduledTransferItem;
import com.banking.platform.transfer.application.port.out.TransferEventOutboxRepository;
import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.RetailTransferType;
import com.banking.platform.transfer.domain.TransferRecord;
import com.banking.platform.transfer.domain.TransferStatus;
import com.banking.platform.transfer.integration.AccountEligibilityClient;
import com.banking.platform.transfer.integration.IdentityPrincipalClient;
import com.banking.platform.transfer.integration.IdentityServiceUnavailableException;
import com.banking.platform.transfer.integration.LedgerExecutionClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("local")
class TransferRepositoryIntegrationTests {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("transfer_test")
            .withUsername("transfer")
            .withPassword("transfer")
            .withInitScript("db/transfer-roles.sql");

    @MockitoBean
    JwtDecoder jwtDecoder;
    @MockitoBean
    IdentityPrincipalClient identityPrincipalClient;
    @MockitoBean
    AccountEligibilityClient accountEligibilityClient;
    @MockitoBean
    LedgerExecutionClient ledgerExecutionClient;

    @Autowired
    MockMvc mockMvc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "transfer_service_app");
        registry.add("spring.datasource.password", () -> "app-test-password");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.user", () -> "transfer_service_migrator");
        registry.add("spring.flyway.password", () -> "migrator-test-password");
        registry.add("spring.flyway.schemas", () -> "transfer_schema");
        registry.add("spring.flyway.default-schema", () -> "transfer_schema");
        registry.add("transfer.events.outbox.enabled", () -> "false");
        registry.add("transfer.scheduled.enabled", () -> "false");
        registry.add("spring.kafka.bootstrap-servers", () -> "localhost:9092");
    }

    @Autowired
    TransferRepository repository;

    @Autowired
    RetailTransferRepository retailRepository;

    @Autowired
    TransferEventOutboxRepository eventOutbox;

    @Autowired
    ScheduledTransferRepository scheduledTransferRepository;

    @Autowired
    DataSource dataSource;

    @Autowired
    TestRestTemplate restTemplate;

    @Test
    void persistsAndReadsTransferWithoutCrossSchemaForeignKey() {
        UUID transferId = UUID.randomUUID();
        Instant now = Instant.now();
        TransferRecord transfer = new TransferRecord(
                transferId, UUID.randomUUID(), "CORPORATE_OUTBOUND", "operation-ref",
                new BigDecimal("125.5000"), "USD", UUID.randomUUID(), 1,
                "PENDING", TransferStatus.PENDING_APPROVAL, "maker", "correlation",
                now, now);

        repository.insert(transfer);

        assertThat(repository.find(transferId))
                .isPresent()
                .get()
                .extracting(TransferRecord::status)
                .isEqualTo(TransferStatus.PENDING_APPROVAL);
    }

    @Test
    void returnsAccessDeniedWhenIdentityMappingIsMissing() throws Exception {
        UUID transferId = UUID.randomUUID();
        Instant now = Instant.now();
        repository.insert(new TransferRecord(
                transferId, UUID.randomUUID(), "CORPORATE_OUTBOUND",
                "identity-missing-probe", new BigDecimal("100.00"), "USD",
                UUID.randomUUID(), 1, "PENDING", TransferStatus.PENDING_APPROVAL,
                "maker-subject", "correlation", now, now));
        when(jwtDecoder.decode("missing-identity-token"))
                .thenReturn(jwt("missing-identity-token", "unknown-subject", Map.of()));
        when(identityPrincipalClient.get("missing-identity-token"))
                .thenThrow(new org.springframework.security.access.AccessDeniedException(
                        "Identity mapping is not active"));
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("missing-identity-token");

        ResponseEntity<String> response = restTemplate.exchange(
                "/v1/transfers/" + transferId,
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().toString())
                .contains("application/problem+json");
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(response.getBody()).path("code").asText())
                .isEqualTo("AUTH.ACCESS_DENIED");
    }

    @Test
    void publicTransferReadRequiresOwnerOrExplicitReadGrant() {
        UUID transferId = UUID.randomUUID();
        UUID organizationId = UUID.randomUUID();
        Instant now = Instant.now();
        repository.insert(new TransferRecord(
                transferId, organizationId, "CORPORATE_OUTBOUND",
                "private-operation-reference", new BigDecimal("125.00"), "USD",
                UUID.randomUUID(), 1, "PENDING", TransferStatus.PENDING_APPROVAL,
                "maker-subject", "correlation", now, now));
        when(jwtDecoder.decode("transfer-owner-token"))
                .thenReturn(jwt("transfer-owner-token", "maker-subject", Map.of()));
        when(jwtDecoder.decode("transfer-stranger-token"))
                .thenReturn(jwt("transfer-stranger-token", "stranger-subject", Map.of()));
        when(jwtDecoder.decode("transfer-reader-token"))
                .thenReturn(jwt("transfer-reader-token", "reader-subject",
                        Map.of("transfer_permissions", List.of("transfer:read"))));
        when(jwtDecoder.decode("transfer-scoped-reader-token"))
                .thenReturn(jwt("transfer-scoped-reader-token", "scoped-reader-subject",
                        Map.of("transfer_grants", List.of(Map.of(
                                "permission", "transfer:read",
                                "scopeType", "TRANSFER",
                                "scopeId", transferId.toString())))));
        when(identityPrincipalClient.get("transfer-owner-token"))
                .thenReturn(principal());
        when(identityPrincipalClient.get("transfer-stranger-token"))
                .thenReturn(principal());
        when(identityPrincipalClient.get("transfer-reader-token"))
                .thenReturn(principal(new IdentityPrincipalClient.IdentityPrincipal.Grant(
                        "transfer:read", "ORGANIZATION", organizationId.toString())));
        when(identityPrincipalClient.get("transfer-scoped-reader-token"))
                .thenReturn(principal());

        ResponseEntity<String> owner = getTransfer(transferId, "transfer-owner-token");
        ResponseEntity<String> unrelated = getTransfer(transferId, "transfer-stranger-token");
        ResponseEntity<String> reader = getTransfer(transferId, "transfer-reader-token");
        ResponseEntity<String> scopedReader =
                getTransfer(transferId, "transfer-scoped-reader-token");

        assertThat(owner.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(owner.getBody()).contains("private-operation-reference");
        assertThat(unrelated.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(String.valueOf(unrelated.getBody()))
                .doesNotContain("private-operation-reference");
        assertThat(reader.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(scopedReader.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void transferExecutionRequiresRestrictedIdentityGrantBeforeChangingState() {
        UUID transferId = UUID.randomUUID();
        Instant now = Instant.now();
        repository.insert(new TransferRecord(
                transferId, UUID.randomUUID(), "CORPORATE_OUTBOUND",
                "execution-probe", new BigDecimal("125.00"), "USD",
                UUID.randomUUID(), 1, "APPROVED", TransferStatus.APPROVED,
                "maker-subject", "correlation", now, now));
        when(jwtDecoder.decode("executor-token"))
                .thenReturn(jwt("executor-token", "executor", Map.of(
                        "transfer_permissions", List.of("transfer:execute"))));
        when(identityPrincipalClient.get("executor-token")).thenReturn(principal());
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("executor-token");

        ResponseEntity<String> response = restTemplate.exchange(
                "/v1/transfers/" + transferId + "/execute",
                HttpMethod.POST, new HttpEntity<>(headers), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(repository.find(transferId)).isPresent()
                .get().extracting(TransferRecord::status).isEqualTo(TransferStatus.APPROVED);
    }

    @Test
    void transferReadGrantCannotInvokeStateChangingRefreshEndpoints() throws SQLException {
        UUID transferId = UUID.randomUUID();
        UUID organizationId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Instant now = Instant.now();
        repository.insert(new TransferRecord(
                transferId, organizationId, "INTERBANK", "refresh-probe",
                new BigDecimal("125.00"), "USD", UUID.randomUUID(), 1,
                "PENDING", TransferStatus.PENDING_APPROVAL, "maker-subject",
                "correlation", now, now, paymentId, "PENDING"));
        TransferRecord transferBeforeRefresh = repository.find(transferId).orElseThrow();
        int auditCountBeforeRefresh = transferAuditCount(transferId);
        when(jwtDecoder.decode("refresh-reader-token"))
                .thenReturn(jwt("refresh-reader-token", "reader", Map.of()));
        when(identityPrincipalClient.get("refresh-reader-token")).thenReturn(principal(
                new IdentityPrincipalClient.IdentityPrincipal.Grant(
                        "transfer:read", "ORGANIZATION", organizationId.toString())));
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth("refresh-reader-token");

        ResponseEntity<String> approvalRefresh = restTemplate.exchange(
                "/v1/transfers/" + transferId + "/approval/refresh",
                HttpMethod.POST, new HttpEntity<>(headers), String.class);
        ResponseEntity<String> paymentRefresh = restTemplate.exchange(
                "/v1/transfers/" + transferId + "/payment/refresh",
                HttpMethod.POST, new HttpEntity<>(headers), String.class);

        assertThat(approvalRefresh.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(paymentRefresh.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(repository.find(transferId)).contains(transferBeforeRefresh);
        assertThat(transferAuditCount(transferId)).isEqualTo(auditCountBeforeRefresh);
    }

    @Test
    void applicationRoleCanPerformRequiredTransferWrites() {
        UUID organizationId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        Instant now = Instant.now();
        TransferRecord transfer = new TransferRecord(
                transferId, organizationId, "CORPORATE_OUTBOUND", "runtime-permissions",
                new BigDecimal("125.5000"), "USD", null, null,
                "PENDING", TransferStatus.PENDING_APPROVAL, "maker", "correlation",
                now, now);

        repository.insert(transfer);
        repository.updateApproval(
                transferId, UUID.randomUUID(), 1, "APPROVED", TransferStatus.PENDING_APPROVAL);
        repository.updatePayment(
                transferId, UUID.randomUUID(), "PENDING", TransferStatus.PROCESSING);
        String corporateIdempotencyKey = "corporate-" + UUID.randomUUID();
        repository.saveIdempotency(
                corporateIdempotencyKey, "maker", organizationId,
                "CORPORATE_OUTBOUND", "a".repeat(64), transferId);
        repository.audit(
                transferId, "maker", "APPROVAL", UUID.randomUUID(), 1,
                "APPROVED", "correlation");

        assertThat(repository.find(transferId)).isPresent();
        assertThat(repository.findIdempotentTransfer(
                corporateIdempotencyKey, "maker", organizationId,
                "CORPORATE_OUTBOUND")).isPresent();

        UUID retailTransferId = UUID.randomUUID();
        String retailIdempotencyKey = "retail-" + UUID.randomUUID();
        RetailTransferRecord retailTransfer = new RetailTransferRecord(
                retailTransferId, UUID.randomUUID(), RetailTransferType.INTERNAL,
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "VND", TransferStatus.ACCEPTED,
                null, "retail-correlation", now, now);

        retailRepository.insert(retailTransfer);
        retailRepository.updateStatus(
                retailTransferId, TransferStatus.SETTLED, UUID.randomUUID());
        retailRepository.saveIdempotency(
                retailIdempotencyKey, "maker", "branch:scope",
                "retail-internal-transfer", "b".repeat(64), null, retailTransferId);
        retailRepository.audit(
                retailTransferId, "maker", "LEDGER_POST", "SETTLED",
                "retail-correlation");

        assertThat(retailRepository.find(retailTransferId))
                .isPresent()
                .get()
                .extracting(RetailTransferRecord::status)
                .isEqualTo(TransferStatus.SETTLED);
        assertThat(retailRepository.findReplay(
                retailIdempotencyKey, "maker", "branch:scope",
                "retail-internal-transfer"))
                .isPresent();
        assertThat(retailRepository.findIdempotencyKey(retailTransferId))
                .contains(retailIdempotencyKey);
        assertThat(retailRepository.isSubmittedBy(retailTransferId, "maker")).isTrue();
        assertThat(retailRepository.isSubmittedBy(retailTransferId, "another-user")).isFalse();
        assertThat(retailRepository.isSubmittedBy(UUID.randomUUID(), "maker")).isFalse();
    }

    @Test
    void replaysSharedP0RetailInternalInteractionFixtures() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode happy = interactionFixture("p0-internal-transfer-happy.json");
        JsonNode problems = interactionFixture("p0-internal-transfer-problems.json");
        String token = "server-access-token";
        UUID partyId = UUID.fromString("3f4e5d6c-7a8b-4c9d-8e0f-1a2b3c4d5e6f");
        UUID userId = UUID.fromString("4f5e6d7c-8a9b-4d0e-9f1a-2b3c4d5e6f70");

        for (JsonNode entry : happy.path("cases")) {
            JsonNode provider = entry.path("provider");
            if (!provider.isObject()) continue;
            JsonNode bff = entry.path("bff");
            JsonNode body = bff.path("backendRequest").path("body");
            UUID source = UUID.fromString(body.path("sourceAccountId").asText());
            UUID destination = UUID.fromString(body.path("destinationAccountId").asText());
            UUID branch = UUID.fromString(body.path("processingBranchId").asText());
            String key = bff.path("input").path("idempotencyKey").asText();
            JsonNode req = provider.path("mockMvc");
            JsonNode expect = provider.path("expect");

            reset(jwtDecoder, identityPrincipalClient, accountEligibilityClient, ledgerExecutionClient);
            stubAuthorizedRetailPrincipal(token, partyId, userId, source, destination, branch);
            when(accountEligibilityClient.get(any(UUID.class), anyString())).thenAnswer(invocation ->
                    eligible(UUID.fromString(invocation.getArgument(0).toString()), partyId, "ACTIVE"));
            when(ledgerExecutionClient.postInternalJournal(any(), any(), any(), any(), anyString(), anyString()))
                    .thenReturn(UUID.fromString("d3333333-3333-4333-8333-333333333333"));

            String firstTransferId = null;
            for (int attempt = 0; attempt < expect.path("repeat").asInt(1); attempt++) {
                MvcResult result = mockMvc.perform(post(req.path("path").asText())
                                .header("Authorization", "Bearer " + token)
                                .header("Content-Type", "application/json")
                                .header("Idempotency-Key", key)
                                .content(mapper.writeValueAsString(body)))
                        .andExpect(status().is(expect.path("status").asInt()))
                        .andExpect(content().contentTypeCompatibleWith(
                                expect.path("contentType").asText()))
                        .andReturn();
                JsonNode payload = mapper.readTree(result.getResponse().getContentAsString());
                for (JsonNode field : expect.path("requiredFields")) {
                    assertThat(payload.has(field.asText()))
                            .as("required RetailTransferRecord field %s", field.asText()).isTrue();
                }
                String transferId = payload.path("transferId").asText();
                assertThat(transferId).isNotBlank();
                if (firstTransferId == null) {
                    firstTransferId = transferId;
                } else {
                    assertThat(transferId).as("idempotent replay transferId").isEqualTo(firstTransferId);
                }
            }
        }

        for (JsonNode entry : problems.path("cases")) {
            JsonNode provider = entry.path("provider");
            if (!provider.isObject()) continue;
            JsonNode req = provider.path("mockMvc");
            JsonNode expect = provider.path("expect");
            JsonNode input = entry.path("bff").path("input");
            UUID source = UUID.fromString(input.path("body").path("sourceAccountId").asText());
            UUID destination = UUID.fromString(input.path("body").path("destinationAccountId").asText());
            UUID branch = UUID.fromString(input.path("branchId").asText());
            String key = input.path("idempotencyKey").asText();
            ObjectNode body = mapper.createObjectNode();
            body.put("operationType", "INTERNAL");
            body.set("sourceAccountId", input.path("body").path("sourceAccountId"));
            body.set("destinationAccountId", input.path("body").path("destinationAccountId"));
            body.put("processingBranchId", branch.toString());
            body.put("amount", input.path("body").path("amount").asText());
            body.put("currency", "VND");

            reset(jwtDecoder, identityPrincipalClient, accountEligibilityClient, ledgerExecutionClient);
            when(jwtDecoder.decode(token)).thenReturn(jwt(token, "p0-customer", Map.of()));
            switch (entry.path("providerTrigger").asText()) {
                case "validation-400" -> {
                    stubAuthorizedRetailPrincipal(token, partyId, userId, source, destination, branch);
                    when(accountEligibilityClient.get(source, token)).thenReturn(eligible(source, partyId, "ACTIVE"));
                    when(accountEligibilityClient.get(destination, token)).thenReturn(eligible(destination, partyId, "BLOCKED"));
                }
                case "unauthorized-401" -> { /* no Authorization header */ }
                case "forbidden-403" -> when(identityPrincipalClient.get(token)).thenReturn(null);
                case "not-found-404" -> {
                    stubAuthorizedRetailPrincipal(token, partyId, userId, source, destination, branch);
                    when(accountEligibilityClient.get(destination, token)).thenReturn(eligible(destination, partyId, "ACTIVE"));
                }
                case "conflict-409" -> {
                    stubAuthorizedRetailPrincipal(token, partyId, userId, source, destination, branch);
                    when(accountEligibilityClient.get(source, token))
                            .thenReturn(eligible(source, UUID.randomUUID(), "ACTIVE"));
                    when(accountEligibilityClient.get(destination, token)).thenReturn(eligible(destination, partyId, "ACTIVE"));
                }
                case "identity-unavailable-503" ->
                        when(identityPrincipalClient.get(token))
                                .thenThrow(new IdentityServiceUnavailableException());
                default -> throw new IllegalArgumentException(
                        "Unsupported P0 provider trigger: " + entry.path("providerTrigger").asText());
            }

            var builder = post(req.path("path").asText())
                    .header("Content-Type", "application/json")
                    .header("Idempotency-Key", key)
                    .content(mapper.writeValueAsString(body));
            if (!req.path("omitAuthorization").asBoolean(false)) {
                builder.header("Authorization", "Bearer " + token);
            }
            MvcResult result = mockMvc.perform(builder)
                    .andExpect(status().is(expect.path("status").asInt()))
                    .andExpect(content().contentTypeCompatibleWith(expect.path("contentType").asText()))
                    .andReturn();
            JsonNode problem = mapper.readTree(result.getResponse().getContentAsString());
            for (String field : List.of("type", "title", "status", "detail", "instance",
                    "code", "correlationId", "retryable")) {
                assertThat(problem.has(field)).as("RFC 9457 field %s", field).isTrue();
            }
            assertThat(problem.path("code").asText()).isEqualTo(expect.path("code").asText());
            assertThat(problem.path("retryable").asBoolean()).isEqualTo(expect.path("retryable").asBoolean());
            if (expect.has("wwwAuthenticate")) {
                assertThat(result.getResponse().getHeader("WWW-Authenticate"))
                        .isEqualTo(expect.path("wwwAuthenticate").asText());
            }
        }
    }

    private void stubAuthorizedRetailPrincipal(String token, UUID partyId, UUID userId,
                                               UUID source, UUID destination, UUID branch) {
        when(jwtDecoder.decode(token)).thenReturn(jwt(token, "p0-customer", Map.of()));
        when(identityPrincipalClient.get(token)).thenReturn(
                new IdentityPrincipalClient.IdentityPrincipal(userId, partyId, List.of(
                        new IdentityPrincipalClient.IdentityPrincipal.Grant(
                                "transfer:submit", "SELF", partyId.toString()),
                        new IdentityPrincipalClient.IdentityPrincipal.Grant(
                                "account:read", "ACCOUNT", source.toString()),
                        new IdentityPrincipalClient.IdentityPrincipal.Grant(
                                "account:read", "ACCOUNT", destination.toString()),
                        new IdentityPrincipalClient.IdentityPrincipal.Grant(
                                "branch:read", "BRANCH", branch.toString()))));
    }

    private AccountEligibilityClient.AccountEligibilityResponse eligible(
            UUID accountId, UUID partyId, String status) {
        return new AccountEligibilityClient.AccountEligibilityResponse(
                accountId, partyId, "PAYMENT", "VND", status);
    }

    @Test
    void replaysSharedP1RetailInternalDetailInteractionFixtures() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode fixture = interactionFixture("p1-internal-transfer-detail.json");
        String token = "server-access-token";
        UUID partyId = UUID.fromString("3f4e5d6c-7a8b-4c9d-8e0f-1a2b3c4d5e6f");
        UUID userId = UUID.fromString("4f5e6d7c-8a9b-4d0e-9f1a-2b3c4d5e6f70");
        String actor = "p0-customer";

        for (JsonNode entry : fixture.path("cases")) {
            JsonNode provider = entry.path("provider");
            if (!provider.isObject()) continue;
            String trigger = provider.path("trigger").asText();
            if (trigger.isBlank()) trigger = entry.path("providerTrigger").asText();
            JsonNode req = provider.path("mockMvc");
            JsonNode expect = provider.path("expect");
            String transferId = entry.path("bff").path("input").path("transferId").asText();

            reset(jwtDecoder, identityPrincipalClient, accountEligibilityClient, ledgerExecutionClient);
            when(jwtDecoder.decode(token)).thenReturn(jwt(token, actor, Map.of()));

            UUID tid = UUID.fromString(transferId);
            UUID source = UUID.fromString("1c29a3c8-5d8d-494d-aee2-7e365b713789");
            UUID destination = UUID.fromString("30a2be95-7c33-4a06-9075-ea10954f332c");
            UUID branch = UUID.fromString("ec15165c-841e-4e31-bd37-e9c4dd9d7af1");

            switch (trigger) {
                case "detail-happy" -> {
                    stubAuthorizedRetailPrincipal(token, partyId, userId, source, destination, branch);
                    insertRetailTransferForReplay(tid, source, destination, branch, actor, userId,
                            TransferStatus.SETTLED, UUID.fromString("d3333333-3333-4333-8333-333333333333"));
                }
                case "detail-unknown-or-not-owner-403" -> {
                    stubAuthorizedRetailPrincipal(token, partyId, userId, source, destination, branch);
                    // transferId is random/unknown: isSubmittedBy returns false => AccessDenied (403)
                }
                case "detail-unauthorized-401" -> { /* no Authorization header */ }
                case "detail-forbidden-403" -> {
                    when(identityPrincipalClient.get(token)).thenReturn(null);
                    insertRetailTransferForReplay(tid, source, destination, branch, "another-actor", userId,
                            TransferStatus.SETTLED, UUID.fromString("d3333333-3333-4333-8333-333333333333"));
                }
                default -> throw new IllegalArgumentException("Unsupported P1 detail trigger: " + trigger);
            }

            var builder = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(req.path("path").asText());
            if (!req.path("omitAuthorization").asBoolean(false)) {
                builder.header("Authorization", "Bearer " + token);
            }
            MvcResult result = mockMvc.perform(builder)
                    .andExpect(status().is(expect.path("status").asInt()))
                    .andExpect(content().contentTypeCompatibleWith(expect.path("contentType").asText()))
                    .andReturn();
            JsonNode payload = mapper.readTree(result.getResponse().getContentAsString());
            if (expect.has("requiredFields")) {
                for (JsonNode field : expect.path("requiredFields")) {
                    assertThat(payload.has(field.asText())).as("required field %s", field.asText()).isTrue();
                }
                assertThat(payload.path("transferId").asText()).isEqualTo(transferId);
            } else {
                for (String field : List.of("type", "title", "status", "detail", "instance", "code", "correlationId", "retryable")) {
                    assertThat(payload.has(field)).as("RFC 9457 field %s", field).isTrue();
                }
                assertThat(payload.path("code").asText()).isEqualTo(expect.path("code").asText());
                assertThat(payload.path("retryable").asBoolean()).isEqualTo(expect.path("retryable").asBoolean());
                if (expect.has("wwwAuthenticate")) {
                    assertThat(result.getResponse().getHeader("WWW-Authenticate")).isEqualTo(expect.path("wwwAuthenticate").asText());
                }
            }
        }
    }

    @Test
    void replaysSharedP1RetailInternalReconcileInteractionFixtures() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode fixture = interactionFixture("p1-internal-transfer-reconcile.json");
        String token = "server-access-token";
        UUID partyId = UUID.fromString("3f4e5d6c-7a8b-4c9d-8e0f-1a2b3c4d5e6f");
        UUID userId = UUID.fromString("4f5e6d7c-8a9b-4d0e-9f1a-2b3c4d5e6f70");
        String actor = "p0-customer";

        for (JsonNode entry : fixture.path("cases")) {
            JsonNode provider = entry.path("provider");
            if (!provider.isObject()) continue;
            String trigger = provider.path("trigger").asText();
            if (trigger.isBlank()) trigger = entry.path("providerTrigger").asText();
            JsonNode req = provider.path("mockMvc");
            JsonNode expect = provider.path("expect");
            String transferId = entry.path("bff").path("input").path("transferId").asText();

            reset(jwtDecoder, identityPrincipalClient, accountEligibilityClient, ledgerExecutionClient);
            when(jwtDecoder.decode(token)).thenReturn(jwt(token, actor, Map.of()));

            UUID tid = UUID.fromString(transferId);
            UUID source = UUID.fromString("1c29a3c8-5d8d-494d-aee2-7e365b713789");
            UUID destination = UUID.fromString("30a2be95-7c33-4a06-9075-ea10954f332c");
            UUID branch = UUID.fromString("ec15165c-841e-4e31-bd37-e9c4dd9d7af1");

            switch (trigger) {
                case "reconcile-happy" -> {
                    stubAuthorizedRetailPrincipal(token, partyId, userId, source, destination, branch);
                    String operationKey = "p1-reconcile-" + UUID.randomUUID();
                    insertRetailTransferForReplay(tid, source, destination, branch, actor, userId,
                            TransferStatus.PROCESSING, null);
                    retailRepository.saveIdempotency(operationKey, actor, "branch:" + branch,
                            "retail-internal-transfer", "payload-hash-" + UUID.randomUUID(), userId, tid);
                    when(ledgerExecutionClient.getByOperationKey(operationKey))
                            .thenReturn(new LedgerExecutionClient.LedgerOperationResponse(
                                    UUID.fromString("d3333333-3333-4333-8333-333333333333"), "POSTED"));
                }
                case "reconcile-unknown-or-not-owner-403" -> {
                    stubAuthorizedRetailPrincipal(token, partyId, userId, source, destination, branch);
                    // transferId is random/unknown: isSubmittedBy returns false => AccessDenied (403)
                }
                case "reconcile-forbidden-403" -> {
                    when(identityPrincipalClient.get(token)).thenReturn(null);
                    insertRetailTransferForReplay(tid, source, destination, branch, "another-actor", userId,
                            TransferStatus.PROCESSING, null);
                }
                default -> throw new IllegalArgumentException("Unsupported P1 reconcile trigger: " + trigger);
            }

            var builder = post(req.path("path").asText())
                    .header("Content-Type", "application/json");
            if (!req.path("omitAuthorization").asBoolean(false)) {
                builder.header("Authorization", "Bearer " + token);
            }
            MvcResult result = mockMvc.perform(builder)
                    .andExpect(status().is(expect.path("status").asInt()))
                    .andExpect(content().contentTypeCompatibleWith(expect.path("contentType").asText()))
                    .andReturn();
            JsonNode payload = mapper.readTree(result.getResponse().getContentAsString());
            if (expect.has("requiredFields")) {
                for (JsonNode field : expect.path("requiredFields")) {
                    assertThat(payload.has(field.asText())).as("required field %s", field.asText()).isTrue();
                }
                assertThat(payload.path("transferId").asText()).isEqualTo(transferId);
                assertThat(payload.path("status").asText()).isEqualTo("SETTLED");
                assertThat(payload.path("ledgerJournalId").asText()).isEqualTo("d3333333-3333-4333-8333-333333333333");
            } else {
                for (String field : List.of("type", "title", "status", "detail", "instance", "code", "correlationId", "retryable")) {
                    assertThat(payload.has(field)).as("RFC 9457 field %s", field).isTrue();
                }
                assertThat(payload.path("code").asText()).isEqualTo(expect.path("code").asText());
                assertThat(payload.path("retryable").asBoolean()).isEqualTo(expect.path("retryable").asBoolean());
            }
        }
    }

    private void insertRetailTransferForReplay(UUID transferId, UUID source, UUID destination,
                                               UUID branch, String actor, UUID actorUserId,
                                               TransferStatus status, UUID ledgerJournalId) {
        Instant now = Instant.now();
        RetailTransferRecord record = new RetailTransferRecord(
                transferId, UUID.randomUUID(), RetailTransferType.INTERNAL,
                source, destination, branch,
                new BigDecimal("1250.50"), "VND", status,
                ledgerJournalId, "c0ffee00-0000-4000-8000-000000000001", now, now);
        try {
            retailRepository.insert(record);
        } catch (Exception ignored) {
            // test may re-run against same DB state in local debug; record already present
        }
        retailRepository.saveIdempotency("p1-seed-" + transferId + "-" + actor, actor,
                "branch:" + branch, "retail-internal-transfer",
                "seed-hash-" + transferId + actor, actorUserId, transferId);
    }

    private static JsonNode interactionFixture(String fileName) throws Exception {
        String configured = System.getProperty("t5.2.interaction.fixture.dir");
        Path directory;
        if (configured != null && !configured.isBlank()) {
            directory = Path.of(configured);
        } else {
            Path cursor = Path.of("").toAbsolutePath();
            directory = null;
            while (cursor != null) {
                Path candidate = cursor.resolve("docs/specs/testing-strategy/contracts/interactions")
                        .resolve(fileName);
                if (Files.isRegularFile(candidate)) {
                    directory = candidate.getParent();
                    break;
                }
                cursor = cursor.getParent();
            }
            if (directory == null) {
                throw new IllegalStateException("Unable to locate T5.2 interaction fixture " + fileName);
            }
        }
        return new ObjectMapper().readTree(directory.resolve(fileName).toFile());
    }

    private ResponseEntity<String> getTransfer(UUID transferId, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange(
                "/v1/transfers/" + transferId, HttpMethod.GET,
                new HttpEntity<>(headers), String.class);
    }

    private Jwt jwt(String token, String subject, Map<String, Object> claims) {
        Instant now = Instant.now();
        return Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .issuer("http://issuer.test")
                .subject(subject)
                .audience(List.of("transfer-service"))
                .claims(values -> values.putAll(claims))
                .issuedAt(now.minusSeconds(30))
                .expiresAt(now.plusSeconds(300))
                .build();
    }

    private IdentityPrincipalClient.IdentityPrincipal principal(
            IdentityPrincipalClient.IdentityPrincipal.Grant... grants) {
        return new IdentityPrincipalClient.IdentityPrincipal(
                UUID.randomUUID(), null, List.of(grants));
    }

    @Test
    void beneficiariesPolicyAuditAndScheduledTransfersWorkEndToEnd() throws Exception {
        String userToken = "user-nhom-c-token";
        String adminToken = "admin-nhom-c-token";
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        UUID destAccountId = UUID.randomUUID();
        UUID srcAccountId = UUID.randomUUID();
        ObjectMapper mapper = new ObjectMapper();

        when(jwtDecoder.decode(userToken)).thenReturn(Jwt.withTokenValue(userToken)
                .header("alg", "none").subject("sub-user-c").claim("aud", List.of("transfer-service")).build());
        when(identityPrincipalClient.get(userToken)).thenReturn(
                new IdentityPrincipalClient.IdentityPrincipal(userId, UUID.randomUUID(), List.of()));

        when(jwtDecoder.decode(adminToken)).thenReturn(Jwt.withTokenValue(adminToken)
                .header("alg", "none").subject("sub-admin-c").claim("aud", List.of("transfer-service")).build());
        when(identityPrincipalClient.get(adminToken)).thenReturn(
                new IdentityPrincipalClient.IdentityPrincipal(adminId, null, List.of(
                        new IdentityPrincipalClient.IdentityPrincipal.Grant("transfer-policy:manage", "SYSTEM", "ALL"))));

        // 1. Beneficiaries CRUD (V7)
        HttpHeaders userHeaders = new HttpHeaders();
        userHeaders.setBearerAuth(userToken);
        userHeaders.set("Content-Type", "application/json");
        ResponseEntity<String> benCreated = restTemplate.exchange(
                "/v1/beneficiaries", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "nickname", "Ban A",
                        "beneficiaryType", "INTERNAL",
                        "destinationReference", destAccountId.toString()), userHeaders),
                String.class);
        assertThat(benCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String beneficiaryId = mapper.readTree(benCreated.getBody()).path("beneficiaryId").asText();

        ResponseEntity<String> benPatched = restTemplate.exchange(
                "/v1/beneficiaries/" + beneficiaryId, HttpMethod.PATCH,
                new HttpEntity<>(Map.of(
                        "nickname", "Ban A Updated",
                        "beneficiaryType", "INTERNAL",
                        "destinationReference", destAccountId.toString()), userHeaders),
                String.class);
        assertThat(benPatched.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mapper.readTree(benPatched.getBody()).path("nickname").asText()).isEqualTo("Ban A Updated");

        ResponseEntity<Void> benDeleted = restTemplate.exchange(
                "/v1/beneficiaries/" + beneficiaryId, HttpMethod.DELETE,
                new HttpEntity<>(userHeaders), Void.class);
        assertThat(benDeleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // 2. TransferPolicy update denied for regular user, allowed for admin + audit recorded (V8 + V9)
        HttpHeaders adminHeaders = new HttpHeaders();
        adminHeaders.setBearerAuth(adminToken);
        adminHeaders.set("Content-Type", "application/json");
        Map<String, Object> updatePolicy = Map.of(
                "maxPerTxnAmount", 120000000,
                "maxDailyAmount", 600000000,
                "feeMode", "FIXED",
                "feeValue", 0,
                "minFeeAmount", 0,
                "maxFeeAmount", 0);
        ResponseEntity<String> policyDenied = restTemplate.exchange(
                "/v1/transfer-policies/INTERNAL", HttpMethod.PUT,
                new HttpEntity<>(updatePolicy, userHeaders), String.class);
        assertThat(policyDenied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<String> policyOk = restTemplate.exchange(
                "/v1/transfer-policies/INTERNAL", HttpMethod.PUT,
                new HttpEntity<>(updatePolicy, adminHeaders), String.class);
        assertThat(policyOk.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> policyAudit = restTemplate.exchange(
                "/v1/transfer-policies/audit?operationType=INTERNAL", HttpMethod.GET,
                new HttpEntity<>(adminHeaders), String.class);
        assertThat(policyAudit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mapper.readTree(policyAudit.getBody()).size()).isGreaterThanOrEqualTo(1);

        // 3. Scheduled Transfer CRUD (V10)
        ResponseEntity<String> schedCreated = restTemplate.exchange(
                "/v1/scheduled-transfers", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "sourceAccountId", srcAccountId.toString(),
                        "destinationAccountId", destAccountId.toString(),
                        "amount", 100000,
                        "frequency", "MONTHLY",
                        "nextRunDate", "2027-02-01",
                        "note", "Tien nha"), userHeaders),
                String.class);
        assertThat(schedCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String scheduleId = mapper.readTree(schedCreated.getBody()).path("scheduleId").asText();

        ResponseEntity<String> schedPaused = restTemplate.exchange(
                "/v1/scheduled-transfers/" + scheduleId + "/status", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("status", "PAUSED"), userHeaders), String.class);
        assertThat(schedPaused.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mapper.readTree(schedPaused.getBody()).path("status").asText()).isEqualTo("PAUSED");

        ResponseEntity<String> schedUpdated = restTemplate.exchange(
                "/v1/scheduled-transfers/" + scheduleId, HttpMethod.PATCH,
                new HttpEntity<>(Map.of(
                        "destinationAccountId", destAccountId.toString(),
                        "amount", 125000,
                        "frequency", "WEEKLY",
                        "nextRunDate", "2027-02-08",
                        "note", "Tien nha cap nhat"), userHeaders),
                String.class);
        assertThat(schedUpdated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mapper.readTree(schedUpdated.getBody()).path("amount").asInt()).isEqualTo(125000);
        assertThat(mapper.readTree(schedUpdated.getBody()).path("frequency").asText()).isEqualTo("WEEKLY");

        ResponseEntity<Void> schedDeleted = restTemplate.exchange(
                "/v1/scheduled-transfers/" + scheduleId, HttpMethod.DELETE,
                new HttpEntity<>(userHeaders), Void.class);
        assertThat(schedDeleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void scheduledTransferRepositoryClaimsDueWithLeaseAndTracksExecution() {
        UUID scheduleId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        Instant now = Instant.now();
        LocalDate dueDate = LocalDate.of(2027, 1, 2);
        ScheduledTransferItem item = new ScheduledTransferItem(
                scheduleId, "sched-owner-" + UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), branchId,
                new BigDecimal("50000.00"), "VND", "MONTHLY", dueDate,
                "Runner test", "ACTIVE", null, null, null, 0, now, now);
        scheduledTransferRepository.insert(item);

        // Claim sets lease so a second immediate claim cannot double-pick the same row.
        var claimed = scheduledTransferRepository.claimNextDue(dueDate, now, now.plusSeconds(120));
        assertThat(claimed).isPresent();
        assertThat(claimed.get().scheduleId()).isEqualTo(scheduleId);
        assertThat(claimed.get().attemptCount()).isEqualTo(1);
        assertThat(scheduledTransferRepository.claimNextDue(dueDate, now, now.plusSeconds(120)))
                .isEmpty();

        // Mark failed keeps it ACTIVE and records lastError + retry backoff.
        UUID failedTransferId = UUID.randomUUID();
        scheduledTransferRepository.markExecutionFailed(
                scheduleId, failedTransferId, "TRANSFER_FAILED:INSUFFICIENT_FUNDS",
                now.plusSeconds(300), now);
        var afterFail = scheduledTransferRepository.findByIdAndOwner(scheduleId, item.ownerSubject());
        assertThat(afterFail).isPresent();
        assertThat(afterFail.get().status()).isEqualTo("ACTIVE");
        assertThat(afterFail.get().lastTransferId()).isEqualTo(failedTransferId);
        assertThat(afterFail.get().lastError()).isEqualTo("TRANSFER_FAILED:INSUFFICIENT_FUNDS");

        // After backoff expires, re-claim and mark succeeded advances next_run_date and clears error.
        var reclaimed = scheduledTransferRepository.claimNextDue(dueDate, now.plusSeconds(301), now.plusSeconds(420));
        assertThat(reclaimed).isPresent();
        UUID settledTransferId = UUID.randomUUID();
        scheduledTransferRepository.markExecutionSucceeded(
                scheduleId, "ACTIVE", dueDate.plusMonths(1), settledTransferId, now.plusSeconds(302));
        var afterSuccess = scheduledTransferRepository.findByIdAndOwner(scheduleId, item.ownerSubject());
        assertThat(afterSuccess).isPresent();
        assertThat(afterSuccess.get().status()).isEqualTo("ACTIVE");
        assertThat(afterSuccess.get().nextRunDate()).isEqualTo(dueDate.plusMonths(1));
        assertThat(afterSuccess.get().lastTransferId()).isEqualTo(settledTransferId);
        assertThat(afterSuccess.get().lastError()).isNull();
        assertThat(afterSuccess.get().attemptCount()).isZero();
    }

    @Test
    void applicationRoleCannotCreateDatabaseObjectsOrReadFlywayHistory() throws SQLException {
        assertPermissionDenied("CREATE SCHEMA transfer_app_probe");
        assertPermissionDenied(
                "CREATE TABLE transfer_schema.transfer_app_probe (id BIGINT)");
        assertPermissionDenied(
                "SELECT * FROM transfer_schema.flyway_schema_history");
    }

    @Test
    void applicationRoleCanPersistAndPublishTransferFailureEvents() {
        UUID transferId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        RetailTransferRecord transfer = new RetailTransferRecord(
                transferId, transactionId, RetailTransferType.INTERNAL,
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "VND", TransferStatus.PROCESSING,
                null, "corr-outbox", now, now);
        retailRepository.insert(transfer);
        retailRepository.saveIdempotency("outbox-" + UUID.randomUUID(), "maker",
                "branch:scope", "retail-internal-transfer", "c".repeat(64),
                userId, transferId);

        assertThat(retailRepository.markFailed(transferId, "INSUFFICIENT_FUNDS")).isTrue();
        retailRepository.insertTransferFailedEvent(UUID.randomUUID(), transferId,
                transactionId, userId, "INSUFFICIENT_FUNDS", "corr-outbox", now);

        var claimed = eventOutbox.claimNext(now.plusSeconds(1), now.plusSeconds(60))
                .orElseThrow();
        assertThat(claimed.aggregateId()).isEqualTo(transferId);
        assertThat(claimed.payload()).contains(userId.toString(), transferId.toString());
        eventOutbox.markPublished(claimed.eventId(), now.plusSeconds(2));
        assertThat(eventOutbox.claimNext(now.plusSeconds(3), now.plusSeconds(60))).isEmpty();
    }

    private void assertPermissionDenied(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            SQLException exception = assertThrows(SQLException.class, () -> statement.execute(sql));
            assertThat(exception.getSQLState()).isEqualTo("42501");
        }
    }

    private int transferAuditCount(UUID transferId) throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                        postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT count(*) FROM transfer_schema.transfer_audit WHERE transfer_id=?")) {
            statement.setObject(1, transferId);
            try (var result = statement.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }
}
