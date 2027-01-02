package com.banking.platform.notification.application.port.out;

import com.banking.platform.notification.domain.NotificationAttempt;
import com.banking.platform.notification.domain.NotificationInboxItem;
import com.banking.platform.notification.domain.NotificationRecord;
import com.banking.platform.notification.domain.NotificationRequest;
import com.banking.platform.notification.domain.NotificationStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository {
    Optional<NotificationRecord> findByKey(String notificationKey);
    NotificationRecord insert(NotificationRequest request);
    NotificationRecord find(UUID notificationId);
    void enqueueDelivery(UUID notificationId);
    Optional<DeliveryDispatch> claimNextDelivery(
            UUID claimToken, Instant now, Instant leaseExpiresAt);
    int markExpiredDeliveriesForReconciliation(Instant now);
    boolean recordDeliveryResult(DeliveryDispatch dispatch, NotificationStatus status,
                                 String providerReference, String errorCode);
    NotificationRecord updateStatus(UUID notificationId,
                                    com.banking.platform.notification.domain.NotificationStatus status);
    NotificationAttempt insertAttempt(UUID notificationId, int attemptNumber,
                                      com.banking.platform.notification.domain.NotificationStatus status,
                                      String providerReference, String errorCode);
    List<NotificationAttempt> findAttempts(UUID notificationId);
    boolean recordTransferFailure(UUID eventId, String consumerName, String eventType,
                                  NotificationRequest request, UUID transferId,
                                  String failureCode, Instant occurredAt);
    default boolean recordTransferSettled(UUID eventId, String consumerName, String eventType,
                                          NotificationRequest request, UUID transferId,
                                          Instant occurredAt) {
        return false;
    }
    List<NotificationInboxItem> findInbox(String recipientRef, int limit);
    Optional<NotificationInboxItem> markRead(UUID notificationId, String recipientRef,
                                             Instant readAt);

    record DeliveryDispatch(NotificationRecord notification, UUID claimToken) {
    }
}
