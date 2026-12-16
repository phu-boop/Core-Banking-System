package com.banking.platform.notification.domain;

import java.time.Instant;
import java.util.UUID;

public record NotificationInboxItem(
        UUID notificationId,
        String templateCode,
        String resourceType,
        UUID resourceId,
        String failureCode,
        String correlationId,
        Instant createdAt,
        Instant readAt) {
}
