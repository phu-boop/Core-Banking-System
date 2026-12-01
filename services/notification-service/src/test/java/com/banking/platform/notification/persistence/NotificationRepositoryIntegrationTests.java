package com.banking.platform.notification.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.banking.platform.notification.NotificationServiceApplication;
import com.banking.platform.notification.application.NotificationService;
import com.banking.platform.notification.application.port.out.NotificationRepository;
import com.banking.platform.notification.domain.NotificationRecord;
import com.banking.platform.notification.domain.NotificationRequest;
import com.banking.platform.notification.domain.NotificationStatus;
import java.util.UUID;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(classes = NotificationServiceApplication.class)
class NotificationRepositoryIntegrationTests {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("notification_test");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("notification.outbox.enabled", () -> "false");
    }

    @Autowired
    NotificationRepository repository;

    @Autowired
    NotificationService service;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transactionTemplate;

    @BeforeEach
    void clear() {
        jdbc.update("DELETE FROM notification_schema.notification_attempts");
        jdbc.update("DELETE FROM notification_schema.notification_delivery_outbox");
        jdbc.update("DELETE FROM notification_schema.notifications");
    }

    @Test
    void deliveryIntentIsDurableAndExpiredDispatchIsHeldWithoutRetry() {
        NotificationRecord created = service.request(new NotificationRequest(
                "notify-outbox-" + UUID.randomUUID(), "recipient", "TEMPLATE",
                "EMAIL", "corr"));
        assertThat(repository.claimNextDelivery(UUID.randomUUID(), Instant.now(),
                Instant.now().plusSeconds(30))).isEmpty();
        transactionTemplate.executeWithoutResult(status -> {
            service.deliver(created.notificationId());
            status.setRollbackOnly();
        });
        assertThat(repository.claimNextDelivery(UUID.randomUUID(), Instant.now(),
                Instant.now().plusSeconds(30))).isEmpty();

        service.deliver(created.notificationId());
        service.deliver(created.notificationId());
        Instant claimedAt = Instant.now();
        var dispatch = repository.claimNextDelivery(UUID.randomUUID(), claimedAt,
                claimedAt.plusSeconds(1)).orElseThrow();
        assertThat(repository.claimNextDelivery(UUID.randomUUID(), claimedAt,
                claimedAt.plusSeconds(1))).isEmpty();
        repository.markExpiredDeliveriesForReconciliation(claimedAt.plusSeconds(2));

        assertThat(repository.find(created.notificationId()).status())
                .isEqualTo(NotificationStatus.UNRESOLVED);
        assertThat(repository.findAttempts(created.notificationId()))
                .singleElement()
                .satisfies(attempt -> {
                    assertThat(attempt.status()).isEqualTo(NotificationStatus.UNRESOLVED);
                    assertThat(attempt.errorCode()).isEqualTo("DELIVERY_OUTCOME_UNKNOWN");
                });
        assertThat(repository.claimNextDelivery(UUID.randomUUID(), claimedAt.plusSeconds(3),
                claimedAt.plusSeconds(33))).isEmpty();
        assertThat(service.deliver(created.notificationId()).status())
                .isEqualTo(NotificationStatus.UNRESOLVED);
        assertThat(repository.claimNextDelivery(UUID.randomUUID(), claimedAt.plusSeconds(4),
                claimedAt.plusSeconds(34))).isEmpty();

        assertThat(repository.recordDeliveryResult(dispatch, NotificationStatus.DELIVERED,
                "provider-ref", null)).isTrue();
        assertThat(repository.find(created.notificationId()).status())
                .isEqualTo(NotificationStatus.DELIVERED);
        assertThat(repository.findAttempts(created.notificationId()))
                .singleElement()
                .satisfies(attempt -> assertThat(attempt.status())
                        .isEqualTo(NotificationStatus.DELIVERED));
    }

    @Test
    void requestAndAttemptArePersistedWithoutFinancialState() {
        String key = "notify-" + UUID.randomUUID();
        NotificationRecord record = repository.insert(new NotificationRequest(
                key, "recipient-1", "TRANSFER_COMPLETED", "EMAIL", "corr-1"));

        repository.insertAttempt(record.notificationId(), 1,
                NotificationStatus.DELIVERED, "mock-1", null);
        NotificationRecord delivered = repository.updateStatus(
                record.notificationId(), NotificationStatus.DELIVERED);

        assertThat(delivered.status()).isEqualTo(NotificationStatus.DELIVERED);
        assertThat(repository.findAttempts(record.notificationId())).hasSize(1);
        assertThat(repository.findByKey(key).orElseThrow().notificationId())
                .isEqualTo(record.notificationId());
    }
}
