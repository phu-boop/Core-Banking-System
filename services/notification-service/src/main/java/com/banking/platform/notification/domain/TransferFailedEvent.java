package com.banking.platform.notification.domain;

import java.time.Instant;
import java.util.UUID;

public record TransferFailedEvent(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        UUID transferId,
        UUID transactionId,
        UUID recipientUserId,
        String failureCode,
        String correlationId) {
}
