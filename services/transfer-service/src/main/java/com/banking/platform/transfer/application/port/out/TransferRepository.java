package com.banking.platform.transfer.application.port.out;

import com.banking.platform.transfer.domain.TransferRecord;
import com.banking.platform.transfer.domain.TransferStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransferRepository {
    Optional<IdempotencyRecord> findIdempotentTransfer(
            String key, String actor, UUID organizationId, String operation);

    void saveIdempotency(String key, String actor, UUID organizationId,
                         String operation, String payloadHash, UUID transferId);

    void insert(TransferRecord transfer);

    Optional<TransferRecord> find(UUID transferId);

    List<TransferRecord> findByOrganization(
            UUID organizationId, TransferStatus status, int offset, int limit);

    long countByOrganization(UUID organizationId, TransferStatus status);

    void updateApproval(UUID transferId, UUID approvalRequestId, Integer policyVersion,
                        String approvalStatus, TransferStatus status);

    void updatePayment(UUID transferId, UUID paymentRequestId, String paymentStatus,
                       TransferStatus status);

    void audit(UUID transferId, String actor, String action, UUID approvalRequestId,
               Integer policyVersion, String result, String correlationId);

    record IdempotencyRecord(UUID transferId, String payloadHash) {
    }
}
