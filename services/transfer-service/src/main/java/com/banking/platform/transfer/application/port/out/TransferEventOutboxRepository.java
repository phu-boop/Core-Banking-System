package com.banking.platform.transfer.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface TransferEventOutboxRepository {
    Optional<OutboxEvent> claimNext(Instant now, Instant leaseUntil);

    void markPublished(UUID eventId, Instant publishedAt);

    void markFailed(UUID eventId, Instant nextAttemptAt, String error);

    record OutboxEvent(UUID eventId, UUID aggregateId, String payload, int attemptCount) {
    }
}
