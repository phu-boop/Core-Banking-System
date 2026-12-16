package com.banking.platform.notification.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.banking.platform.notification.NotificationServiceApplication;
import com.banking.platform.notification.application.NotificationService;
import com.banking.platform.notification.application.port.out.NotificationRepository;
import com.banking.platform.notification.domain.NotificationRecord;
import com.banking.platform.notification.domain.NotificationRequest;
import com.banking.platform.notification.domain.NotificationStatus;
import com.banking.platform.notification.domain.TransferFailedEvent;
import com.banking.platform.notification.integration.IdentityPrincipalClient;
import java.util.UUID;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(classes = NotificationServiceApplication.class)
@AutoConfigureMockMvc
class NotificationRepositoryIntegrationTests {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12")
            .withDatabaseName("notification_test")
            .withInitScript("db/notification-test-roles.sql");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.user", postgres::getUsername);
        registry.add("spring.flyway.password", postgres::getPassword);
        registry.add("notification.outbox.enabled", () -> "false");
        registry.add("notification.kafka.enabled", () -> "false");
        registry.add("spring.kafka.bootstrap-servers", () -> "localhost:9092");
        registry.add("notification.security.issuer-uri",
                () -> "http://localhost:8180/realms/core-banking");
        registry.add("notification.security.jwk-set-uri",
                () -> "http://localhost:8180/realms/core-banking/protocol/openid-connect/certs");
        registry.add("notification.security.allow-http", () -> "true");
    }

    @Autowired
    NotificationRepository repository;

    @Autowired
    NotificationService service;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    MockMvc mockMvc;

    @org.springframework.boot.test.mock.mockito.MockBean
    IdentityPrincipalClient identityPrincipalClient;

    @org.springframework.boot.test.mock.mockito.MockBean
    JwtDecoder jwtDecoder;

    @BeforeEach
    void clear() {
        jdbc.update("DELETE FROM notification_schema.notification_attempts");
        jdbc.update("DELETE FROM notification_schema.notification_delivery_outbox");
        jdbc.update("DELETE FROM notification_schema.processed_events");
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

    @Test
    void transferFailureEventCreatesOneRecipientScopedInboxItemAndReadIsScoped() {
        UUID userId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        TransferFailedEvent event = new TransferFailedEvent(
                UUID.randomUUID(), "TransferFailed", 1, Instant.now(), transferId,
                UUID.randomUUID(), userId, "INSUFFICIENT_FUNDS", "corr-notification");

        assertThat(service.recordTransferFailed(event)).isTrue();
        assertThat(service.recordTransferFailed(event)).isFalse();
        assertThat(service.inbox(userId.toString(), 100)).hasSize(1);
        assertThat(service.inbox(UUID.randomUUID().toString(), 100)).isEmpty();

        NotificationRecord inserted = repository.findByKey("transfer-failed:" + transferId)
                .orElseThrow();
        UUID notificationId = inserted.notificationId();
        assertThat(service.markRead(notificationId, UUID.randomUUID().toString())).isEmpty();
        var read = service.markRead(notificationId, userId.toString()).orElseThrow();
        assertThat(read.readAt()).isNotNull();
        assertThat(service.inbox(userId.toString(), 100))
                .singleElement()
                .extracting(item -> item.readAt())
                .isNotNull();
    }

    @Test
    void inboxHttpEndpointsRequireAuthenticationAndUseIdentityRecipient() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID anotherUserId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        TransferFailedEvent event = new TransferFailedEvent(
                UUID.randomUUID(), "TransferFailed", 1, Instant.now(), transferId,
                UUID.randomUUID(), userId, "INSUFFICIENT_FUNDS", "corr-http");
        service.recordTransferFailed(event);
        NotificationRecord inserted = repository.findByKey("transfer-failed:" + transferId)
                .orElseThrow();

        mockMvc.perform(get("/v1/notifications"))
                .andExpect(status().isUnauthorized());

        when(identityPrincipalClient.get("owner-token"))
                .thenReturn(new IdentityPrincipalClient.IdentityPrincipal(userId));
        mockMvc.perform(get("/v1/notifications")
                        .with(jwt().jwt(token -> token.tokenValue("owner-token"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].notificationId")
                        .value(inserted.notificationId().toString()));

        when(identityPrincipalClient.get("other-token"))
                .thenReturn(new IdentityPrincipalClient.IdentityPrincipal(anotherUserId));
        mockMvc.perform(post("/v1/notifications/{id}/read", inserted.notificationId())
                        .with(jwt().jwt(token -> token.tokenValue("other-token"))))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/v1/notifications/{id}/read", inserted.notificationId())
                        .with(jwt().jwt(token -> token.tokenValue("owner-token"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readAt").isNotEmpty());
    }
}
