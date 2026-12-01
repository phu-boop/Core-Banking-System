package com.banking.platform.notification.application;

import com.banking.platform.notification.application.port.out.NotificationRepository;
import com.banking.platform.notification.application.port.out.NotificationRepository.DeliveryDispatch;
import com.banking.platform.notification.application.port.out.NotificationDeliveryPort;
import com.banking.platform.notification.application.port.out.NotificationDeliveryPort.DeliveryResult;
import com.banking.platform.notification.domain.NotificationStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "notification.outbox.enabled", havingValue = "true",
        matchIfMissing = true)
public class NotificationDeliveryDispatcher {
    private static final Logger LOGGER =
            LoggerFactory.getLogger(NotificationDeliveryDispatcher.class);

    private final NotificationRepository repository;
    private final NotificationDeliveryPort deliveryPort;
    private final long leaseDurationMillis;

    public NotificationDeliveryDispatcher(
            NotificationRepository repository,
            NotificationDeliveryPort deliveryPort,
            @Value("${notification.outbox.lease-duration-ms:120000}") long leaseDurationMillis) {
        if (leaseDurationMillis <= 0) {
            throw new IllegalArgumentException("Outbox lease duration must be positive");
        }
        this.repository = repository;
        this.deliveryPort = deliveryPort;
        this.leaseDurationMillis = leaseDurationMillis;
    }

    @Scheduled(fixedDelayString = "${notification.outbox.poll-delay-ms:1000}")
    public void dispatchPending() {
        Instant now = Instant.now();
        int expired = repository.markExpiredDeliveriesForReconciliation(now);
        if (expired > 0) {
            LOGGER.error("{} expired notification dispatch(es) were held for reconciliation",
                    expired);
        }
        repository.claimNextDelivery(UUID.randomUUID(), now,
                        now.plus(Duration.ofMillis(leaseDurationMillis)))
                .ifPresent(this::deliver);
    }

    private void deliver(DeliveryDispatch dispatch) {
        try {
            DeliveryResult delivery = deliveryPort.deliver(dispatch.notification());
            NotificationStatus status = delivery.status();
            if (status != NotificationStatus.DELIVERED
                    && status != NotificationStatus.FAILED) {
                status = NotificationStatus.UNRESOLVED;
            }
            String errorCode = status == NotificationStatus.UNRESOLVED
                    ? "INVALID_DELIVERY_RESPONSE" : delivery.errorCode();
            repository.recordDeliveryResult(dispatch, status,
                    delivery.providerReference(), errorCode);
        } catch (RuntimeException exception) {
            repository.recordDeliveryResult(dispatch, NotificationStatus.UNRESOLVED,
                    null, "DELIVERY_OUTCOME_UNKNOWN");
            LOGGER.error("Notification delivery outcome is unresolved for notification {}",
                    dispatch.notification().notificationId(), exception);
        }
    }
}
