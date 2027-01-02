package com.banking.platform.notification.domain;

import java.time.Instant;
import java.util.UUID;

public record NotificationOutboxItem(
        UUID notificationId,
        String notificationKey,
        String recipientRef,
        String templateCode,
        String channel,
        String status,
        Instant createdAt,
        Instant updatedAt,
        Instant leaseExpiresAt,
        String errorCode) {}
