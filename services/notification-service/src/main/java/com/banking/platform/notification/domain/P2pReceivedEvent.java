package com.banking.platform.notification.domain;

import java.time.Instant;
import java.util.UUID;

public record P2pReceivedEvent(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        UUID transferId,
        UUID transactionId,
        UUID recipientUserId,
        UUID sourceAccountId,
        UUID destinationAccountId,
        java.math.BigDecimal amount,
        String correlationId) {}
