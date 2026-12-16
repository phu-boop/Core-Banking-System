package com.banking.platform.notification.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.banking.platform.notification.NotificationServiceApplication;
import com.banking.platform.notification.domain.TransferFailedEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@EmbeddedKafka(
        partitions = 1,
        topics = "banking.transfer.events.v1",
        bootstrapServersProperty = "spring.kafka.bootstrap-servers")
@SpringBootTest(classes = NotificationServiceApplication.class)
@TestPropertySource(properties = {
        "notification.kafka.enabled=true",
        "notification.kafka.topic=banking.transfer.events.v1",
        "notification.kafka.dead-letter-topic=banking.transfer.events.v1.DLT",
        "notification.kafka.retry-attempts=1",
        "spring.kafka.consumer.group-id=notification-transfer-failure-integration-test",
        "notification.outbox.enabled=false"
})
class TransferFailedKafkaIntegrationTests {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("notification_kafka_test")
            .withInitScript("db/notification-test-roles.sql");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.user", postgres::getUsername);
        registry.add("spring.flyway.password", postgres::getPassword);
        registry.add("notification.security.issuer-uri",
                () -> "http://localhost:8180/realms/core-banking");
        registry.add("notification.security.jwk-set-uri",
                () -> "http://localhost:8180/realms/core-banking/protocol/openid-connect/certs");
        registry.add("notification.security.allow-http", () -> "true");
    }

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper objectMapper;

    @BeforeEach
    void clear() {
        jdbc.update("DELETE FROM notification_schema.notification_attempts");
        jdbc.update("DELETE FROM notification_schema.notification_delivery_outbox");
        jdbc.update("DELETE FROM notification_schema.processed_events");
        jdbc.update("DELETE FROM notification_schema.notifications");
    }

    @Test
    void consumesAndDeduplicatesTransferFailedEvent() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        TransferFailedEvent event = new TransferFailedEvent(
                eventId, "TransferFailed", 1, Instant.now(), transferId,
                UUID.randomUUID(), UUID.randomUUID(), "INSUFFICIENT_FUNDS",
                "correlation-kafka");
        String payload = objectMapper.writeValueAsString(event);

        kafkaTemplate.send("banking.transfer.events.v1", transferId.toString(), payload)
                .get();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(notificationCount(transferId)).isEqualTo(1));

        kafkaTemplate.send("banking.transfer.events.v1", transferId.toString(), payload)
                .get();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(notificationCount(transferId)).isEqualTo(1);
            assertThat(processedEventCount(eventId)).isEqualTo(1);
        });
    }

    private int notificationCount(UUID transferId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM notification_schema.notifications
                WHERE notification_key = ?
                """, Integer.class, "transfer-failed:" + transferId);
    }

    private int processedEventCount(UUID eventId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM notification_schema.processed_events
                WHERE event_id = ? AND consumer_name = 'transfer-failed-inbox-v1'
                """, Integer.class, eventId.toString());
    }
}
