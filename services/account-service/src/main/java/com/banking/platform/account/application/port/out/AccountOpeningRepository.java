package com.banking.platform.account.application.port.out;

import com.banking.platform.account.domain.AccountOpeningDecisionType;
import com.banking.platform.account.domain.AccountOpeningRequestRecord;
import com.banking.platform.account.domain.AccountOpeningStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountOpeningRepository {
    AccountOpeningRequestRecord insertRequest(AccountOpeningRequestRecord request);

    Optional<AccountOpeningRequestRecord> findById(UUID requestId);

    Optional<AccountOpeningRequestRecord> lockForDecision(UUID requestId);

    List<AccountOpeningRequestRecord> listByBranch(
            UUID branchId, AccountOpeningStatus status, int offset, int size);

    long countByBranch(UUID branchId, AccountOpeningStatus status);

    void markCompleted(UUID requestId, UUID decidedByUserId, String decidedByActor,
                       String reason, UUID accountId);

    void markRejected(UUID requestId, UUID decidedByUserId, String decidedByActor, String reason);

    void markCancelled(UUID requestId);

    int insertIdempotencyReservation(String actor, String operation, String key, String payloadHash);

    Optional<IdempotencyRecord> findIdempotency(String actor, String operation, String key);

    void completeIdempotency(String actor, String operation, String key, String responseBody);

    void recordAudit(UUID requestId, UUID partyId, UUID branchId, String actor, UUID actorUserId,
                     String action, String result, String correlationId);

    record IdempotencyRecord(String payloadHash, String responseBody) {}

    default AccountOpeningDecisionType approveDecision() {
        return AccountOpeningDecisionType.APPROVE;
    }
}
