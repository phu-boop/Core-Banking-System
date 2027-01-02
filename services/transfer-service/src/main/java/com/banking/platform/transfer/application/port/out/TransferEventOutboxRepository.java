package com.banking.platform.transfer.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.List;

public interface TransferEventOutboxRepository {
    Optional<OutboxEvent> claimNext(Instant now, Instant leaseUntil);

    void markPublished(UUID eventId, Instant publishedAt);

    void markFailed(UUID eventId, Instant nextAttemptAt, String error);

    List<OutboxSummary> list(String status, int offset, int limit);

    long count(String status);

    int replay(UUID eventId, Instant nextAttemptAt);

    record OutboxEvent(UUID eventId, UUID aggregateId, String payload, int attemptCount) {
    }

    record OutboxSummary(
            UUID eventId,
            UUID aggregateId,
            String eventType,
            String status,
            int attemptCount,
            String lastError,
            Instant nextAttemptAt,
            Instant createdAt,
            Instant updatedAt) {}
}
