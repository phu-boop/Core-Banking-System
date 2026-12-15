package com.banking.platform.transfer.application.port.out;

import com.banking.platform.transfer.domain.RetailTransferRecord;
import com.banking.platform.transfer.domain.TransferStatus;
import java.util.Optional;
import java.util.UUID;

public interface RetailTransferRepository {
    Optional<RetailIdempotencyRecord> findReplay(
            String key, String actor, String businessScope, String operation);

    void saveIdempotency(String key, String actor, String businessScope,
                         String operation, String payloadHash, UUID transferId);

    void insert(RetailTransferRecord transfer);

    Optional<RetailTransferRecord> find(UUID transferId);

    boolean isSubmittedBy(UUID transferId, String actorSubject);

    void updateStatus(UUID transferId, TransferStatus status, UUID ledgerJournalId);

    void audit(UUID transferId, String actor, String action, String result,
               String correlationId);

    Optional<String> findIdempotencyKey(UUID transferId);

    record RetailIdempotencyRecord(UUID transferId, String payloadHash) {
    }
}
