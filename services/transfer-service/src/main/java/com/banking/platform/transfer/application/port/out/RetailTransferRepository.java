package com.banking.platform.transfer.application.port.out;

import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.TransferStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RetailTransferRepository {
    Optional<RetailIdempotencyRecord> findReplay(
            String key, String actor, String businessScope, String operation);

    void saveIdempotency(String key, String actor, String businessScope,
                         String operation, String payloadHash, UUID actorUserId,
                         UUID transferId);

    void insert(RetailTransferRecord transfer);

    Optional<RetailTransferRecord> find(UUID transferId);

    List<RetailTransferRecord> findByActor(
            String actorSubject,
            UUID accountId,
            TransferStatus status,
            Instant from,
            Instant to,
            int offset,
            int limit);

    long countByActor(
            String actorSubject,
            UUID accountId,
            TransferStatus status,
            Instant from,
            Instant to);

    default List<RetailTransferRecord> findByActorIncludingDestinationAccount(
            String actorSubject,
            UUID ownedAccountId,
            TransferStatus status,
            Instant from,
            Instant to,
            int offset,
            int limit) {
        return findByActor(actorSubject, ownedAccountId, status, from, to, offset, limit);
    }

    default long countByActorIncludingDestinationAccount(
            String actorSubject,
            UUID ownedAccountId,
            TransferStatus status,
            Instant from,
            Instant to) {
        return countByActor(actorSubject, ownedAccountId, status, from, to);
    }

    boolean isSubmittedBy(UUID transferId, String actorSubject);

    void updateStatus(UUID transferId, TransferStatus status, UUID ledgerJournalId);

    boolean markFailed(UUID transferId, String failureCode);

    Optional<UUID> findActorUserId(UUID transferId);

    void insertTransferFailedEvent(UUID eventId, UUID transferId, UUID transactionId,
                                   UUID recipientUserId, String failureCode,
                                   String correlationId, java.time.Instant occurredAt);

    default void insertTransferSettledEvent(UUID eventId, UUID transferId, UUID transactionId,
                                            UUID recipientUserId, String correlationId,
                                            java.time.Instant occurredAt) {}

    default void insertP2pReceivedEvent(UUID eventId, UUID transferId, UUID transactionId,
                                        UUID recipientUserId, UUID sourceAccountId,
                                        UUID destinationAccountId, java.math.BigDecimal amount,
                                        String correlationId, java.time.Instant occurredAt) {}

    void audit(UUID transferId, String actor, String action, String result,
               String correlationId);

    Optional<String> findIdempotencyKey(UUID transferId);

    Optional<RetailIdempotencyRecord> findIdempotencyForUpdate(
            String key, String actor, String scope, String operation);

    java.util.List<UUID> findUnknownTransfersOlderThan(java.time.Duration age);

    record RetailIdempotencyRecord(UUID transferId, String payloadHash) {
    }
}
