package com.banking.platform.notification.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.banking.platform.notification.NotificationServiceApplication;
import com.banking.platform.notification.domain.UserRegistrationOtpEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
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
        topics = {
                "banking.user-registration.otp.v1",
                "banking.user-registration.otp.v1.DLT"
        },
        bootstrapServersProperty = "spring.kafka.bootstrap-servers")
@SpringBootTest(classes = NotificationServiceApplication.class)
@TestPropertySource(properties = {
        "notification.kafka.enabled=true",
        "notification.registration-otp.kafka.topic=banking.user-registration.otp.v1",
        "notification.kafka.retry-attempts=1",
        "notification.kafka.initial-backoff-ms=50",
        "spring.kafka.consumer.group-id=notification-otp-integration-test",
        "notification.outbox.enabled=false",
        "notification.mail.enabled=false"
})
class UserRegistrationOtpKafkaIntegrationTests {
    private static final String TOPIC = "banking.user-registration.otp.v1";
    private static final String DLT = TOPIC + ".DLT";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("notification_otp_test")
            .withInitScript("db/notification-test-roles.sql");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.user", postgres::getUsername);
        registry.add("spring.flyway.password", postgres::getPassword);
        registry.add("notification.security.issuer-uri",
                () -> "https://issuer.test/realms/banking");
        registry.add("notification.security.jwk-set-uri",
                () -> "https://issuer.test/realms/banking/protocol/openid-connect/certs");
    }

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    Environment environment;

    @BeforeEach
    void clear() {
        jdbc.update("DELETE FROM notification_schema.otp_tokens");
        jdbc.update("DELETE FROM notification_schema.notification_attempts");
        jdbc.update("DELETE FROM notification_schema.notification_delivery_outbox");
        jdbc.update("DELETE FROM notification_schema.processed_events");
        jdbc.update("DELETE FROM notification_schema.notifications");
    }

    @Test
    void consumesOtpEventIdempotentlyAndStoresSaltedHash() throws Exception {
        UUID requestId = UUID.randomUUID();
        String otp = "123456";
        UserRegistrationOtpEvent event = new UserRegistrationOtpEvent(
                UUID.randomUUID(), "UserRegistrationOtp", 1, Instant.now(), requestId,
                "customer@example.test", otp, null, null, Instant.now().plusSeconds(600), "corr-otp");
        String payload = objectMapper.writeValueAsString(event);

        kafkaTemplate.send(TOPIC, requestId.toString(), payload).get();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(otpTokenCount(requestId)).isEqualTo(1));
        assertThat(jdbc.queryForObject("""
                SELECT otp_code_hash FROM notification_schema.otp_tokens WHERE request_id = ?
                """, String.class, requestId)).isNotEqualTo(otp).hasSize(64);

        kafkaTemplate.send(TOPIC, requestId.toString(), payload).get();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(otpTokenCount(requestId)).isEqualTo(1));
    }

    @Test
    void poisonEventIsRoutedToDeadLetterTopicWithoutRetry() throws Exception {
        kafkaTemplate.send(TOPIC, "poison-" + UUID.randomUUID(), "{not-valid-json").get();

        List<String> deadLetters = consumeDlt();
        assertThat(deadLetters).anyMatch(value -> value.contains("not-valid-json"));
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM notification_schema.otp_tokens", Integer.class)).isZero();
    }

    private int otpTokenCount(UUID requestId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM notification_schema.otp_tokens WHERE request_id = ?
                """, Integer.class, requestId);
    }

    private List<String> consumeDlt() {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                environment.getProperty("spring.kafka.bootstrap-servers"),
                ConsumerConfig.GROUP_ID_CONFIG, "notification-otp-dlt-verify-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<String> values = new ArrayList<>();
        try (Consumer<String, String> consumer =
                     new DefaultKafkaConsumerFactory<String, String>(props).createConsumer()) {
            consumer.subscribe(List.of(DLT));
            await().atMost(Duration.ofSeconds(10)).until(() -> {
                ConsumerRecords<String, String> polled = consumer.poll(Duration.ofMillis(200));
                polled.forEach(record -> values.add(record.value()));
                return !values.isEmpty();
            });
        }
        return values;
    }
}
