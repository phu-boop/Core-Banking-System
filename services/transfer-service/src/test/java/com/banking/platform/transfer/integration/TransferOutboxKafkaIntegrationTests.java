package com.banking.platform.transfer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.banking.platform.error.contract.OpenApiContractVerifier;
import com.banking.platform.transfer.TransferServiceApplication;
import com.banking.platform.transfer.application.TransferFailedEventPublisher;
import com.banking.platform.transfer.application.port.out.TransferEventOutboxRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@EmbeddedKafka(
        partitions = 1,
        topics = "banking.transfer.events.v1",
        bootstrapServersProperty = "spring.kafka.bootstrap-servers")
@SpringBootTest(classes = TransferServiceApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("local")
class TransferOutboxKafkaIntegrationTests {
    private static final String TOPIC = "banking.transfer.events.v1";
    private static final String ISSUER = "https://issuer.test/realms/banking";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("transfer_kafka_test")
            .withUsername("transfer")
            .withPassword("transfer")
            .withInitScript("db/transfer-roles.sql");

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
        registry.add("transfer.security.issuer-uri", () -> ISSUER);
        registry.add("transfer.security.jwk-set-uri", () -> ISSUER + "/certs");
        registry.add("transfer.security.audience", () -> "transfer-service");
        registry.add("transfer.events.outbox.enabled", () -> "true");
        registry.add("transfer.events.outbox.poll-delay-ms", () -> "60000");
        registry.add("transfer.events.topic", () -> TOPIC);
        registry.add("spring.kafka.consumer.group-id", () -> "transfer-outbox-integration-test");
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MockMvc mockMvc;

    @Test
    void openApiSpecMatchesBffContractDescriptor() throws Exception {
        String body = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/v3/api-docs"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(OpenApiContractVerifier.verify(
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(body),
                OpenApiContractVerifier.resolveDescriptorPath(),
                "transfer-service"))
                .as("transfer-service OpenAPI drift against bff-api-contracts.json")
                .isEmpty();
    }

    @Autowired
    TransferEventOutboxRepository outbox;

    @Autowired
    TransferFailedEventPublisher publisher;

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    org.springframework.core.env.Environment environment;

    @BeforeEach
    void clear() {
        var admin = new org.springframework.jdbc.core.JdbcTemplate(
                new org.springframework.jdbc.datasource.DriverManagerDataSource(
                        postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        admin.update("DELETE FROM transfer_schema.transfer_event_outbox");
    }

    @Test
    void publishesPendingOutboxEventAndMarksItPublishedOnlyAfterBrokerAck() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        String payload = """
                {"eventId":"%s","eventType":"TransferFailed","schemaVersion":1,
                 "occurredAt":"2026-01-01T00:00:00Z","transferId":"%s",
                 "transactionId":"11111111-1111-1111-1111-111111111111",
                 "recipientUserId":"22222222-2222-2222-2222-222222222222",
                 "failureCode":"INSUFFICIENT_FUNDS","correlationId":"corr-outbox"}
                """.formatted(eventId, transferId);
        seedOutbox(eventId, transferId, payload);

        publisher.publishPendingEvents();

        List<ConsumerRecord<String, String>> received = consumeRecords(transferId.toString());
        assertThat(received).hasSize(1);
        assertThat(received.getFirst().key()).isEqualTo(transferId.toString());
        assertThat(received.getFirst().value()).contains("INSUFFICIENT_FUNDS");

        var state = jdbc.queryForMap("""
                SELECT status, attempt_count, published_at, last_error
                FROM transfer_schema.transfer_event_outbox WHERE event_id = ?
                """, eventId);
        assertThat(state.get("status")).isEqualTo("PUBLISHED");
        assertThat(((Number) state.get("attempt_count")).intValue()).isEqualTo(1);
        assertThat(state.get("published_at")).isNotNull();
        assertThat(state.get("last_error")).isNull();
        assertThat(outbox.claimNext(Instant.now(), Instant.now().plusSeconds(60))).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void brokersFailureReschedulesOutboxEventWithDurableBackoff() {
        UUID eventId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        seedOutbox(eventId, transferId, "{\"eventId\":\"" + eventId + "\"}");

        KafkaTemplate<String, String> failingTemplate = mock(KafkaTemplate.class);
        CompletableFuture<?> failed = new CompletableFuture<>();
        failed.completeExceptionally(new KafkaException("broker unavailable"));
        when(failingTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn((CompletableFuture) failed);

        new TransferFailedEventPublisher(outbox, failingTemplate, TOPIC, 1000)
                .publishPendingEvents();

        var state = jdbc.queryForMap("""
                SELECT status, attempt_count, next_attempt_at, last_error, lease_until
                FROM transfer_schema.transfer_event_outbox WHERE event_id = ?
                """, eventId);
        assertThat(state.get("status")).isEqualTo("PENDING");
        assertThat(((Number) state.get("attempt_count")).intValue()).isEqualTo(1);
        assertThat(((java.sql.Timestamp) state.get("next_attempt_at")).toInstant()
                .isAfter(Instant.now())).isTrue();
        assertThat(state.get("last_error").toString()).contains("broker unavailable");
        assertThat(state.get("lease_until")).isNull();
    }

    private void seedOutbox(UUID eventId, UUID transferId, String payload) {
        jdbc.update("""
                INSERT INTO transfer_schema.transfer_event_outbox
                (event_id, aggregate_id, event_type, schema_version, payload, occurred_at,
                 status, next_attempt_at)
                VALUES (?, ?, 'TransferFailed', 1, ?::jsonb, now(), 'PENDING', now())
                """, eventId, transferId, payload);
    }

    private List<ConsumerRecord<String, String>> consumeRecords(String key) {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                environment.getProperty("spring.kafka.bootstrap-servers"),
                ConsumerConfig.GROUP_ID_CONFIG, "transfer-outbox-verify-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<ConsumerRecord<String, String>> records = new ArrayList<>();
        try (Consumer<String, String> consumer =
                     new DefaultKafkaConsumerFactory<String, String>(props).createConsumer()) {
            consumer.subscribe(List.of(TOPIC));
            await().atMost(Duration.ofSeconds(10)).until(() -> {
                ConsumerRecords<String, String> polled = consumer.poll(Duration.ofMillis(200));
                polled.forEach(records::add);
                return records.stream().anyMatch(record -> key.equals(record.key()));
            });
        }
        return records.stream().filter(record -> key.equals(record.key())).toList();
    }
}
